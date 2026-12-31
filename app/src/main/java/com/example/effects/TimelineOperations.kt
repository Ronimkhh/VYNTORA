package com.example.effects

import com.example.model.EasingSpec
import com.example.model.EffectParamValue
import com.example.model.Keyframe
import com.example.model.KeyframeValue
import com.example.model.LayerNode
import com.example.model.ProjectDocument
import com.example.model.PropertyKeys
import java.util.UUID
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Pure, deterministic domain operations for Timeline manipulation, multi-layer editing,
 * trimming, splitting, alignment, and keyframe management.
 */
object TimelineOperations {

    const val MIN_LAYER_DURATION_MS = 120L
    const val KEYFRAME_HIT_TOLERANCE_MS = 45L

    // ==================== KEYFRAME & ANIMATED PROPERTY MUTATIONS ====================

    fun hasKeyframeNear(layer: LayerNode, propertyKey: String, timeMs: Long, toleranceMs: Long = KEYFRAME_HIT_TOLERANCE_MS): Boolean {
        return layer.keyframes.any { it.propertyKey == propertyKey && abs(it.timeMs - timeMs) <= toleranceMs }
    }

    fun hasAnyKeyframeNear(layer: LayerNode, propertyKeys: List<String>, timeMs: Long, toleranceMs: Long = KEYFRAME_HIT_TOLERANCE_MS): Boolean {
        return propertyKeys.any { key -> hasKeyframeNear(layer, key, timeMs, toleranceMs) }
    }

    /**
     * Updates one or more float properties on [layer] (both base fields / effect params AND
     * keyframes at [timeMs]). If a property already has keyframes elsewhere, an interactive edit
     * at [timeMs] automatically inserts/updates a keyframe at [timeMs] so KeyframeEvaluator and
     * live canvas rendering reflect the edit immediately.
     */
    fun updateAnimatedFloatProperties(
        layer: LayerNode,
        updates: Map<String, Float>,
        timeMs: Long,
        autoKeyframeIfAnimated: Boolean = true
    ): LayerNode {
        if (updates.isEmpty()) return layer
        var next = layer
        val safeT = timeMs.coerceAtLeast(0L)
        var nextKeyframes = layer.keyframes

        for ((propKey, rawVal) in updates) {
            next = applyBaseFloatField(next, propKey, rawVal)

            val hasExistingForProp = nextKeyframes.any { it.propertyKey == propKey }
            if (hasExistingForProp && autoKeyframeIfAnimated) {
                nextKeyframes = upsertKeyframeInList(
                    keyframes = nextKeyframes,
                    propertyKey = propKey,
                    timeMs = safeT,
                    value = KeyframeValue.NumberValue(rawVal)
                )
            }
        }
        return next.copy(keyframes = nextKeyframes)
    }

    fun updateAnimatedColorProperty(
        layer: LayerNode,
        propertyKey: String,
        argb: Long,
        timeMs: Long,
        autoKeyframeIfAnimated: Boolean = true
    ): LayerNode {
        var next = applyBaseColorField(layer, propertyKey, argb)
        val safeT = timeMs.coerceAtLeast(0L)
        if (autoKeyframeIfAnimated && next.keyframes.any { it.propertyKey == propertyKey }) {
            next = next.copy(
                keyframes = upsertKeyframeInList(
                    keyframes = next.keyframes,
                    propertyKey = propertyKey,
                    timeMs = safeT,
                    value = KeyframeValue.ColorValue(argb)
                )
            )
        }
        return next
    }

    fun addOrUpdateKeyframe(
        layer: LayerNode,
        propertyKey: String,
        timeMs: Long,
        value: KeyframeValue,
        easing: EasingSpec = EasingSpec()
    ): Pair<LayerNode, Keyframe> {
        val safeT = timeMs.coerceAtLeast(0L)
        val existingIdx = layer.keyframes.indexOfFirst {
            it.propertyKey == propertyKey && abs(it.timeMs - safeT) <= KEYFRAME_HIT_TOLERANCE_MS
        }
        val resultKf: Keyframe
        val updated = if (existingIdx >= 0) {
            val prev = layer.keyframes[existingIdx]
            resultKf = prev.copy(value = value)
            layer.keyframes.mapIndexed { idx, kf -> if (idx == existingIdx) resultKf else kf }
        } else {
            resultKf = Keyframe(propertyKey = propertyKey, timeMs = safeT, value = value, easing = easing)
            (layer.keyframes + resultKf).sortedBy { it.timeMs }
        }
        val withBase = when (value) {
            is KeyframeValue.NumberValue -> applyBaseFloatField(layer, propertyKey, value.value)
            is KeyframeValue.ColorValue -> applyBaseColorField(layer, propertyKey, value.argb)
        }
        return withBase.copy(keyframes = updated) to resultKf
    }

    fun toggleKeyframesAtTime(
        layer: LayerNode,
        entries: List<Pair<String, KeyframeValue>>,
        timeMs: Long
    ): Pair<LayerNode, String?> {
        if (entries.isEmpty()) return layer to null
        val safeT = timeMs.coerceAtLeast(0L)
        val keys = entries.map { it.first }
        val allPresent = keys.all { key -> hasKeyframeNear(layer, key, safeT) }
        return if (allPresent) {
            val updated = layer.keyframes.filterNot { kf ->
                kf.propertyKey in keys && abs(kf.timeMs - safeT) <= KEYFRAME_HIT_TOLERANCE_MS
            }
            layer.copy(keyframes = updated) to null
        } else {
            var cur = layer
            var lastKfId: String? = null
            entries.forEach { (key, value) ->
                if (!hasKeyframeNear(cur, key, safeT)) {
                    val (nextLayer, created) = addOrUpdateKeyframe(cur, key, safeT, value)
                    cur = nextLayer
                    lastKfId = created.id
                }
            }
            cur to lastKfId
        }
    }

    fun moveKeyframe(
        layer: LayerNode,
        keyframeId: String,
        newTimeMs: Long,
        projectDurationMs: Long,
        moveCoincidentTimestampGroup: Boolean = false
    ): LayerNode {
        val target = layer.keyframes.firstOrNull { it.id == keyframeId } ?: return layer
        val clampedT = newTimeMs.coerceIn(0L, projectDurationMs.coerceAtLeast(MIN_LAYER_DURATION_MS))
        val oldT = target.timeMs
        val updated = layer.keyframes.map { kf ->
            val shouldMove = if (moveCoincidentTimestampGroup) {
                abs(kf.timeMs - oldT) <= 10L
            } else {
                kf.id == keyframeId
            }
            if (shouldMove) kf.copy(timeMs = clampedT) else kf
        }
        // Deduplicate if dragged directly on top of another keyframe of the same property
        val deduped = mutableListOf<Keyframe>()
        for (kf in updated.sortedBy { it.timeMs }) {
            val conflictIdx = deduped.indexOfFirst {
                it.propertyKey == kf.propertyKey && abs(it.timeMs - kf.timeMs) <= 8L
            }
            if (conflictIdx >= 0) {
                if (kf.id == keyframeId) deduped[conflictIdx] = kf
            } else {
                deduped.add(kf)
            }
        }
        return layer.copy(keyframes = deduped.sortedBy { it.timeMs })
    }

    fun deleteKeyframe(layer: LayerNode, keyframeId: String): LayerNode {
        return layer.copy(keyframes = layer.keyframes.filterNot { it.id == keyframeId })
    }

    private fun upsertKeyframeInList(
        keyframes: List<Keyframe>,
        propertyKey: String,
        timeMs: Long,
        value: KeyframeValue
    ): List<Keyframe> {
        val existingIdx = keyframes.indexOfFirst {
            it.propertyKey == propertyKey && abs(it.timeMs - timeMs) <= KEYFRAME_HIT_TOLERANCE_MS
        }
        return if (existingIdx >= 0) {
            keyframes.mapIndexed { idx, kf ->
                if (idx == existingIdx) kf.copy(value = value) else kf
            }
        } else {
            (keyframes + Keyframe(propertyKey = propertyKey, timeMs = timeMs, value = value))
                .sortedBy { it.timeMs }
        }
    }

    private fun applyBaseFloatField(layer: LayerNode, propKey: String, v: Float): LayerNode {
        if (propKey.startsWith("fx:")) {
            val parts = propKey.split(":", limit = 3)
            if (parts.size == 3) {
                val instId = parts[1]
                val paramId = parts[2]
                return layer.copy(effects = layer.effects.map { e ->
                    if (e.id == instId) e.copy(params = e.params + (paramId to EffectParamValue.FloatVal(v))) else e
                })
            }
            return layer
        }
        return when (propKey) {
            PropertyKeys.X -> layer.copy(x = v)
            PropertyKeys.Y -> layer.copy(y = v)
            PropertyKeys.Z -> layer.copy(z = v)
            PropertyKeys.WIDTH -> layer.copy(width = v.coerceAtLeast(2f), shape = layer.shape.copy(width = v.coerceAtLeast(2f)))
            PropertyKeys.HEIGHT -> layer.copy(height = v.coerceAtLeast(2f), shape = layer.shape.copy(height = v.coerceAtLeast(2f)))
            PropertyKeys.ROTATION_X -> layer.copy(rotationX = v)
            PropertyKeys.ROTATION_Y -> layer.copy(rotationY = v)
            PropertyKeys.ROTATION_Z -> layer.copy(rotationZ = v)
            PropertyKeys.SCALE_X -> layer.copy(scaleX = v)
            PropertyKeys.SCALE_Y -> layer.copy(scaleY = v)
            PropertyKeys.SKEW_X -> layer.copy(skewX = v)
            PropertyKeys.SKEW_Y -> layer.copy(skewY = v)
            PropertyKeys.OPACITY -> layer.copy(opacity = v.coerceIn(0f, 1f))
            PropertyKeys.STROKE_WIDTH -> layer.copy(stroke = layer.stroke.copy(enabled = true, width = v.coerceAtLeast(0f)))
            PropertyKeys.STROKE_TRIM_END -> layer.copy(stroke = layer.stroke.copy(enabled = true, trimEnd = v.coerceIn(0f, 1f)))
            PropertyKeys.CORNER_RADIUS -> layer.copy(shape = layer.shape.copy(cornerRadius = v.coerceAtLeast(0f)))
            else -> layer
        }
    }

    private fun applyBaseColorField(layer: LayerNode, propKey: String, argb: Long): LayerNode {
        if (propKey.startsWith("fx:")) {
            val parts = propKey.split(":", limit = 3)
            if (parts.size == 3) {
                val instId = parts[1]
                val paramId = parts[2]
                return layer.copy(effects = layer.effects.map { e ->
                    if (e.id == instId) e.copy(params = e.params + (paramId to EffectParamValue.ColorVal(argb))) else e
                })
            }
            return layer
        }
        return when (propKey) {
            PropertyKeys.FILL_COLOR -> layer.copy(fill = layer.fill.copy(solidColorArgb = argb))
            PropertyKeys.STROKE_COLOR -> layer.copy(stroke = layer.stroke.copy(enabled = true, colorArgb = argb))
            else -> layer
        }
    }

    // ==================== SINGLE & MULTI-LAYER TIMING OPERATIONS ====================

    /**
     * Moves a single layer clip horizontally while preserving exact duration AND keeping all
     * keyframes attached to the layer in relative time.
     */
    fun moveLayerClip(layer: LayerNode, newStartMs: Long, projectDurationMs: Long): LayerNode {
        val span = (layer.endTimeMs - layer.startTimeMs).coerceAtLeast(MIN_LAYER_DURATION_MS)
        val maxStart = (projectDurationMs - span).coerceAtLeast(0L)
        val clampedStart = newStartMs.coerceIn(0L, maxStart)
        val delta = clampedStart - layer.startTimeMs
        if (delta == 0L) return layer
        return layer.copy(
            startTimeMs = clampedStart,
            endTimeMs = clampedStart + span,
            keyframes = layer.keyframes.map { kf ->
                kf.copy(timeMs = (kf.timeMs + delta).coerceIn(0L, projectDurationMs))
            }
        )
    }

    /**
     * Resizes ONLY the left edge ([startTimeMs]) of [layer]; keeps [endTimeMs] and absolute keyframes fixed.
     */
    fun trimLayerEdgeStart(layer: LayerNode, newStartMs: Long): LayerNode {
        val maxStart = (layer.endTimeMs - MIN_LAYER_DURATION_MS).coerceAtLeast(0L)
        val safeStart = newStartMs.coerceIn(0L, maxStart)
        val delta = safeStart - layer.startTimeMs
        if (delta == 0L) return layer
        return layer.copy(
            startTimeMs = safeStart,
            audio = layer.audio.copy(sourceStartMs = (layer.audio.sourceStartMs + delta).coerceAtLeast(0L))
        )
    }

    /**
     * Resizes ONLY the right edge ([endTimeMs]) of [layer]; keeps [startTimeMs] and absolute keyframes fixed.
     */
    fun trimLayerEdgeEnd(layer: LayerNode, newEndMs: Long, projectDurationMs: Long): LayerNode {
        val minEnd = layer.startTimeMs + MIN_LAYER_DURATION_MS
        val maxEnd = max(projectDurationMs, minEnd)
        val safeEnd = newEndMs.coerceIn(minEnd, maxEnd)
        if (safeEnd == layer.endTimeMs) return layer
        return layer.copy(endTimeMs = safeEnd)
    }

    /**
     * Adjusts playback speed multiplier (0.25x..4.0x) on [layer], scaling its visible duration
     * and attached keyframe offsets around [layer.startTimeMs] proportionally.
     */
    fun setLayerSpeed(layer: LayerNode, newSpeed: Float, projectDurationMs: Long): LayerNode {
        val safeSpeed = newSpeed.coerceIn(0.25f, 4f)
        val oldSpeed = layer.speed.coerceIn(0.25f, 4f)
        if (abs(safeSpeed - oldSpeed) < 0.001f) return layer
        val oldSpan = (layer.endTimeMs - layer.startTimeMs).coerceAtLeast(MIN_LAYER_DURATION_MS)
        val baseSpan = oldSpan.toDouble() * oldSpeed.toDouble()
        val maxAllowedSpan = max(projectDurationMs - layer.startTimeMs, MIN_LAYER_DURATION_MS)
        val newSpan = (baseSpan / safeSpeed.toDouble()).toLong().coerceIn(MIN_LAYER_DURATION_MS, maxAllowedSpan)
        val ratio = newSpan.toDouble() / oldSpan.toDouble()
        val scaledKeyframes = layer.keyframes.map { kf ->
            val offsetMs = kf.timeMs - layer.startTimeMs
            val nextT = (layer.startTimeMs + (offsetMs * ratio).toLong())
                .coerceIn(0L, projectDurationMs.coerceAtLeast(layer.startTimeMs + newSpan))
            kf.copy(timeMs = nextT)
        }
        return layer.copy(
            speed = safeSpeed,
            endTimeMs = layer.startTimeMs + newSpan,
            keyframes = scaledKeyframes
        )
    }

    fun trimSelectedStartToPlayhead(doc: ProjectDocument, targetIds: Set<String>, playheadMs: Long): ProjectDocument {
        if (targetIds.isEmpty()) return doc
        val updated = doc.layers.map { l ->
            if (l.id !in targetIds || l.locked) l
            else if (playheadMs < l.endTimeMs - MIN_LAYER_DURATION_MS) trimLayerEdgeStart(l, playheadMs)
            else l
        }
        return doc.copy(layers = updated)
    }

    fun trimSelectedEndToPlayhead(doc: ProjectDocument, targetIds: Set<String>, playheadMs: Long): ProjectDocument {
        if (targetIds.isEmpty()) return doc
        val updated = doc.layers.map { l ->
            if (l.id !in targetIds || l.locked) l
            else if (playheadMs > l.startTimeMs + MIN_LAYER_DURATION_MS) trimLayerEdgeEnd(l, playheadMs, doc.durationMs)
            else l
        }
        return doc.copy(layers = updated)
    }

    fun extendSelectedEndToPlayhead(doc: ProjectDocument, targetIds: Set<String>, playheadMs: Long): ProjectDocument {
        return trimSelectedEndToPlayhead(doc, targetIds, playheadMs)
    }

    /**
     * Shifts all [targetIds] together preserving their relative time spacing, durations, and keyframes,
     * aligning the earliest selected layer's start time to [playheadMs] (clamped within project duration).
     */
    fun shiftSelectedStartToPlayhead(doc: ProjectDocument, targetIds: Set<String>, playheadMs: Long): ProjectDocument {
        val selected = doc.layers.filter { it.id in targetIds && !it.locked }
        if (selected.isEmpty()) return doc
        val minStart = selected.minOf { it.startTimeMs }
        val maxEnd = selected.maxOf { it.endTimeMs }
        val rawDelta = playheadMs - minStart
        val minAllowedDelta = -minStart
        val maxAllowedDelta = (doc.durationMs - maxEnd).coerceAtLeast(minAllowedDelta)
        val delta = rawDelta.coerceIn(minAllowedDelta, maxAllowedDelta)
        if (delta == 0L) return doc
        return doc.copy(layers = doc.layers.map { l ->
            if (l.id !in targetIds || l.locked) l
            else l.copy(
                startTimeMs = (l.startTimeMs + delta).coerceAtLeast(0L),
                endTimeMs = (l.endTimeMs + delta).coerceAtMost(doc.durationMs),
                keyframes = l.keyframes.map { kf ->
                    kf.copy(timeMs = (kf.timeMs + delta).coerceIn(0L, doc.durationMs))
                }
            )
        })
    }

    /**
     * Aligns starts of selected layers together preserving each layer's duration & keyframe offsets.
     * For a single selected layer, moves its start to [playheadMs].
     */
    fun alignSelectedLeft(doc: ProjectDocument, targetIds: Set<String>, playheadMs: Long): ProjectDocument {
        val selected = doc.layers.filter { it.id in targetIds && !it.locked }
        if (selected.isEmpty()) return doc
        val anchorStart = if (selected.size == 1) playheadMs else selected.minOf { it.startTimeMs }
        return doc.copy(layers = doc.layers.map { l ->
            if (l.id !in targetIds || l.locked) l else moveLayerClip(l, anchorStart, doc.durationMs)
        })
    }

    /**
     * Aligns ends of selected layers together preserving each layer's duration & keyframe offsets.
     * For a single selected layer, moves its end to [playheadMs] (or project duration if already at 0..end).
     */
    fun alignSelectedRight(doc: ProjectDocument, targetIds: Set<String>, playheadMs: Long): ProjectDocument {
        val selected = doc.layers.filter { it.id in targetIds && !it.locked }
        if (selected.isEmpty()) return doc
        val anchorEnd = if (selected.size == 1) {
            if (playheadMs > MIN_LAYER_DURATION_MS) playheadMs else doc.durationMs
        } else {
            selected.maxOf { it.endTimeMs }
        }
        return doc.copy(layers = doc.layers.map { l ->
            if (l.id !in targetIds || l.locked) l else {
                val span = (l.endTimeMs - l.startTimeMs).coerceAtLeast(MIN_LAYER_DURATION_MS)
                moveLayerClip(l, anchorEnd - span, doc.durationMs)
            }
        })
    }

    /**
     * Sequentially cascades selected layers back-to-back starting from the earliest selected start
     * (or playhead if single), preserving every layer's duration and relative keyframe positions.
     */
    fun cascadeSelectedSequentially(doc: ProjectDocument, targetIds: Set<String>): ProjectDocument {
        val selected = doc.layers.filter { it.id in targetIds && !it.locked }
        if (selected.size < 2) return doc
        var cursor = selected.minOf { it.startTimeMs }
        val newStarts = mutableMapOf<String, Long>()
        for (l in selected) {
            val span = (l.endTimeMs - l.startTimeMs).coerceAtLeast(MIN_LAYER_DURATION_MS)
            val clampedStart = cursor.coerceIn(0L, (doc.durationMs - span).coerceAtLeast(0L))
            newStarts[l.id] = clampedStart
            cursor = min(doc.durationMs, clampedStart + span)
        }
        return doc.copy(layers = doc.layers.map { l ->
            val targetStart = newStarts[l.id]
            if (targetStart == null) l else moveLayerClip(l, targetStart, doc.durationMs)
        })
    }

    /**
     * Splits every layer in [targetIds] that overlaps ([startTimeMs + MIN] .. [endTimeMs - MIN]) at [playheadMs].
     * Returns the updated [ProjectDocument] and the set of newly created right-side layer IDs.
     */
    fun splitSelectedAtPlayhead(doc: ProjectDocument, targetIds: Set<String>, playheadMs: Long): Pair<ProjectDocument, Set<String>> {
        if (targetIds.isEmpty()) return doc to emptySet()
        val newRightIds = mutableSetOf<String>()
        val resultLayers = mutableListOf<LayerNode>()

        for (l in doc.layers) {
            if (l.id !in targetIds || l.locked ||
                playheadMs < l.startTimeMs + MIN_LAYER_DURATION_MS ||
                playheadMs > l.endTimeMs - MIN_LAYER_DURATION_MS
            ) {
                resultLayers.add(l)
                continue
            }

            val effectIdRemap = l.effects.associate { it.id to UUID.randomUUID().toString() }
            val newEffects = l.effects.map { eff ->
                eff.copy(id = effectIdRemap[eff.id] ?: UUID.randomUUID().toString())
            }

            // Build split boundary keyframes for any animated properties so both halves match at playheadMs
            val propsWithKfs = l.keyframes.map { it.propertyKey }.distinct()
            val leftKfs = l.keyframes.filter { it.timeMs <= playheadMs }.toMutableList()
            val rightKfsRaw = l.keyframes.filter { it.timeMs >= playheadMs }.toMutableList()

            for (prop in propsWithKfs) {
                val sampleSample = l.keyframes.first { it.propertyKey == prop }.value
                val boundaryVal: KeyframeValue = when (sampleSample) {
                    is KeyframeValue.NumberValue -> KeyframeValue.NumberValue(
                        KeyframeEvaluator.evalFloat(l.keyframes, prop, playheadMs, sampleSample.value)
                    )
                    is KeyframeValue.ColorValue -> KeyframeValue.ColorValue(
                        KeyframeEvaluator.evalColor(l.keyframes, prop, playheadMs, sampleSample.argb)
                    )
                }
                if (leftKfs.none { it.propertyKey == prop && abs(it.timeMs - playheadMs) <= 10L }) {
                    leftKfs.add(Keyframe(propertyKey = prop, timeMs = playheadMs, value = boundaryVal))
                }
                if (rightKfsRaw.none { it.propertyKey == prop && abs(it.timeMs - playheadMs) <= 10L }) {
                    rightKfsRaw.add(Keyframe(propertyKey = prop, timeMs = playheadMs, value = boundaryVal))
                }
            }

            val rightKfs = rightKfsRaw.map { kf ->
                val remappedKey = if (kf.propertyKey.startsWith("fx:")) {
                    val parts = kf.propertyKey.split(":", limit = 3)
                    if (parts.size == 3) {
                        val mappedInst = effectIdRemap[parts[1]] ?: parts[1]
                        PropertyKeys.effectParam(mappedInst, parts[2])
                    } else kf.propertyKey
                } else kf.propertyKey
                kf.copy(id = UUID.randomUUID().toString(), propertyKey = remappedKey)
            }.sortedBy { it.timeMs }

            val leftClip = l.copy(
                endTimeMs = playheadMs,
                keyframes = leftKfs.sortedBy { it.timeMs }
            )
            val rightId = UUID.randomUUID().toString()
            newRightIds.add(rightId)
            val rightClip = l.copy(
                id = rightId,
                name = "${l.name} (2)",
                startTimeMs = playheadMs,
                audio = l.audio.copy(
                    sourceStartMs = l.audio.sourceStartMs + (playheadMs - l.startTimeMs)
                ),
                effects = newEffects,
                keyframes = rightKfs
            )
            resultLayers.add(leftClip)
            resultLayers.add(rightClip)
        }
        return doc.copy(layers = resultLayers) to newRightIds
    }
}
