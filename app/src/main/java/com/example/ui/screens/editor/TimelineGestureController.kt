package com.example.ui.screens.editor

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Exclusive owner of an active pointer gesture inside the timeline workspace.
 * Enforces strict separation between timeline viewport panning, playhead scrubbing,
 * horizontal clip repositioning, vertical stack reordering, edge trimming, and keyframe dragging.
 */
enum class TimelineGestureOwner {
    IDLE,
    PANNING_TIMELINE,
    SCRUBBING_PLAYHEAD,
    REPOSITIONING_LAYER,
    REORDERING_LAYER,
    TRIMMING_START,
    TRIMMING_END,
    DRAGGING_KEYFRAME,
    PINCH_ZOOMING
}

/**
 * Logical hit zone inside a single stationary layer track row.
 */
sealed class TrackHitZone {
    data class KeyframeHit(val keyframeId: String, val timeMs: Long) : TrackHitZone()
    data object LeftEdge : TrackHitZone()
    data object RightEdge : TrackHitZone()
    data object ClipBody : TrackHitZone()
    data object EmptyTrack : TrackHitZone()
}

/**
 * Centralized gesture-ownership coordinator for the timeline workspace.
 */
@Stable
class TimelineGestureController {
    var activeOwner by mutableStateOf(TimelineGestureOwner.IDLE)
        private set

    var activeLayerId by mutableStateOf<String?>(null)
        private set

    var activeTooltipText by mutableStateOf<String?>(null)

    fun tryClaim(owner: TimelineGestureOwner, layerId: String? = null): Boolean {
        if (owner == TimelineGestureOwner.IDLE) return false
        if (activeOwner == TimelineGestureOwner.IDLE || (activeOwner == owner && activeLayerId == layerId)) {
            activeOwner = owner
            activeLayerId = layerId
            return true
        }
        return false
    }

    fun isOwnedBy(owner: TimelineGestureOwner, layerId: String? = null): Boolean {
        return activeOwner == owner && (layerId == null || activeLayerId == layerId)
    }

    fun release(owner: TimelineGestureOwner) {
        if (activeOwner == owner) {
            activeOwner = TimelineGestureOwner.IDLE
            activeLayerId = null
            activeTooltipText = null
        }
    }

    fun forceReset() {
        activeOwner = TimelineGestureOwner.IDLE
        activeLayerId = null
        activeTooltipText = null
    }
}

/**
 * Pure, deterministic project-time <-> viewport-pixel coordinate math.
 * Used identically by rendering, gesture handling, and unit tests.
 */
object TimelineCoordinateMath {

    fun projectTimeToX(
        timeMs: Long,
        viewCenterMs: Long,
        centerX: Float,
        pxPerMs: Float
    ): Float = centerX + (timeMs - viewCenterMs) * pxPerMs

    fun xToProjectTime(
        x: Float,
        viewCenterMs: Long,
        centerX: Float,
        pxPerMs: Float,
        maxDurationMs: Long
    ): Long {
        if (pxPerMs <= 0f) return viewCenterMs.coerceIn(0L, maxDurationMs)
        val raw = viewCenterMs.toDouble() + (x - centerX).toDouble() / pxPerMs.toDouble()
        return raw.roundToLong().coerceIn(0L, maxDurationMs.coerceAtLeast(0L))
    }

    /**
     * Trackpad-style horizontal viewport pan:
     * dragging left (dragPx < 0) advances viewCenterMs toward later timeline positions;
     * dragging right (dragPx > 0) returns viewCenterMs toward earlier positions.
     */
    fun panViewCenter(
        startViewCenterMs: Long,
        totalDragPx: Float,
        pxPerMs: Float,
        maxDurationMs: Long
    ): Long {
        if (pxPerMs <= 0f) return startViewCenterMs
        val deltaMs = -(totalDragPx.toDouble() / pxPerMs.toDouble())
        return (startViewCenterMs.toDouble() + deltaMs)
            .roundToLong()
            .coerceIn(0L, maxDurationMs.coerceAtLeast(0L))
    }

    /**
     * Computes a new startTimeMs while strictly preserving the clip's duration and
     * clamping within [0L, maxDurationMs - spanMs].
     */
    fun repositionLayerStart(
        initialStartMs: Long,
        spanMs: Long,
        totalDragPx: Float,
        pxPerMs: Float,
        maxDurationMs: Long,
        playheadMs: Long,
        snapToleranceMs: Long = 45L
    ): Long {
        if (pxPerMs <= 0f) return initialStartMs
        val maxStart = (maxDurationMs - spanMs).coerceAtLeast(0L)
        val deltaMs = totalDragPx.toDouble() / pxPerMs.toDouble()
        var candidate = (initialStartMs.toDouble() + deltaMs)
            .roundToLong()
            .coerceIn(0L, maxStart)

        if (snapToleranceMs > 0L) {
            if (abs(candidate - playheadMs) <= snapToleranceMs && playheadMs <= maxStart) {
                candidate = playheadMs
            } else if (abs((candidate + spanMs) - playheadMs) <= snapToleranceMs) {
                val snapped = (playheadMs - spanMs).coerceIn(0L, maxStart)
                if (abs(snapped - candidate) <= snapToleranceMs) {
                    candidate = snapped
                }
            }
        }
        return candidate
    }

    fun hitTestTrackZone(
        localX: Float,
        clipLeftPx: Float,
        clipRightPx: Float,
        edgeHandleWidthPx: Float,
        edgeOutsideSlopPx: Float,
        keyframeTouchRadiusPx: Float,
        keyframeCenters: List<Triple<String, Long, Float>>
    ): TrackHitZone {
        // 1. Keyframe diamonds take top hit priority so animation markers are always easy to grab
        val nearestKf = keyframeCenters
            .filter { abs(localX - it.third) <= keyframeTouchRadiusPx }
            .minByOrNull { abs(localX - it.third) }
        if (nearestKf != null) {
            return TrackHitZone.KeyframeHit(nearestKf.first, nearestKf.second)
        }

        // 2. Left & right edge trim handles
        val clipWidth = clipRightPx - clipLeftPx
        val effectiveEdgeW = edgeHandleWidthPx.coerceAtMost((clipWidth * 0.28f).coerceAtLeast(6f))
        if (localX in (clipLeftPx - edgeOutsideSlopPx)..(clipLeftPx + effectiveEdgeW)) {
            return TrackHitZone.LeftEdge
        }
        if (localX in (clipRightPx - effectiveEdgeW)..(clipRightPx + edgeOutsideSlopPx)) {
            return TrackHitZone.RightEdge
        }

        // 3. Clip body
        if (localX in clipLeftPx..clipRightPx) {
            return TrackHitZone.ClipBody
        }

        // 4. Empty area outside the clip bounds
        return TrackHitZone.EmptyTrack
    }
}
