package com.example.data

import com.example.effects.EffectCatalog
import com.example.effects.EffectParamDef
import com.example.model.AiPatchDraft
import com.example.model.AiPatchOp
import com.example.model.AiVersionEntry
import com.example.model.EffectParamValue
import com.example.model.LayerNode
import com.example.model.ProjectDocument
import com.example.model.ProjectJsonCodec

sealed interface DraftValidationResult {
    data class Valid(val updatedProject: ProjectDocument, val appliedChanges: Int) : DraftValidationResult
    data class Invalid(val reason: String) : DraftValidationResult
}

object AiPatchValidator {
    private const val MAX_LAYERS = 250
    private const val MAX_EFFECTS_PER_LAYER = 30
    private const val MAX_KEYFRAMES_PER_LAYER = 300
    private const val MAX_OPS_PER_DRAFT = 100

    fun validateAndApply(
        current: ProjectDocument,
        draft: AiPatchDraft,
        userPrompt: String
    ): DraftValidationResult {
        if (draft.operations.isEmpty()) {
            return DraftValidationResult.Invalid("The AI draft contained no operations to apply.")
        }
        if (draft.operations.size > MAX_OPS_PER_DRAFT) {
            return DraftValidationResult.Invalid("Draft exceeds maximum of $MAX_OPS_PER_DRAFT operations in a single edit.")
        }

        // Strip nested aiHistory before snapshotting to prevent exponential O(n^2) JSON bloat across edits.
        val beforeSnapshot = ProjectJsonCodec.encode(current.copy(aiHistory = emptyList()), pretty = false)
        var project = current
        val existingAssetIds = current.assets.map { it.id }.toSet()

        for ((index, op) in draft.operations.withIndex()) {
            val stepNum = index + 1
            when (op) {
                is AiPatchOp.SetProjectProperties -> {
                    val w = op.width ?: project.width
                    val h = op.height ?: project.height
                    val fps = op.fps ?: project.fps
                    val dur = op.durationMs ?: project.durationMs
                    if (w !in 64..4320 || h !in 64..4320) {
                        return DraftValidationResult.Invalid("Op #$stepNum: project size ${w}x$h is outside 64..4320 pixels.")
                    }
                    if (fps !in 1..120) {
                        return DraftValidationResult.Invalid("Op #$stepNum: frame rate $fps fps is outside 1..120 fps.")
                    }
                    if (dur !in 500L..7_200_000L) {
                        return DraftValidationResult.Invalid("Op #$stepNum: duration ${dur}ms must be between 0.5s and 2h.")
                    }
                    project = project.copy(
                        name = op.name?.take(48)?.ifBlank { project.name } ?: project.name,
                        width = w,
                        height = h,
                        fps = fps,
                        durationMs = dur,
                        backgroundColorArgb = op.backgroundColorArgb ?: project.backgroundColorArgb
                    )
                }

                is AiPatchOp.AddLayer -> {
                    if (project.layers.size >= MAX_LAYERS) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer limit ($MAX_LAYERS) reached.")
                    }
                    if (project.layers.any { it.id == op.layer.id }) {
                        return DraftValidationResult.Invalid("Op #$stepNum: duplicate layer id '${op.layer.id}'.")
                    }
                    val layerError = validateLayer(op.layer, project, existingAssetIds)
                    if (layerError != null) {
                        return DraftValidationResult.Invalid("Op #$stepNum: $layerError")
                    }
                    val mutable = project.layers.toMutableList()
                    val insertAt = op.index?.coerceIn(0, mutable.size) ?: mutable.size
                    mutable.add(insertAt, op.layer)
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.UpdateLayer -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' was not found.")
                    }
                    val old = project.layers[idx]
                    val updated = old.copy(
                        name = op.name?.take(64)?.ifBlank { old.name } ?: old.name,
                        x = op.x ?: old.x,
                        y = op.y ?: old.y,
                        z = op.z ?: old.z,
                        width = (op.width ?: old.width).coerceIn(2f, 8000f),
                        height = (op.height ?: old.height).coerceIn(2f, 8000f),
                        rotationX = op.rotationX ?: old.rotationX,
                        rotationY = op.rotationY ?: old.rotationY,
                        rotationZ = op.rotationZ ?: old.rotationZ,
                        scaleX = (op.scaleX ?: old.scaleX).coerceIn(-10f, 10f),
                        scaleY = (op.scaleY ?: old.scaleY).coerceIn(-10f, 10f),
                        skewX = (op.skewX ?: old.skewX).coerceIn(-85f, 85f),
                        skewY = (op.skewY ?: old.skewY).coerceIn(-85f, 85f),
                        opacity = (op.opacity ?: old.opacity).coerceIn(0f, 1f),
                        blendMode = op.blendMode ?: old.blendMode,
                        fill = when {
                            op.fill != null -> op.fill
                            op.fillColorArgb != null -> old.fill.copy(
                                type = com.example.model.FillType.SOLID,
                                solidColorArgb = op.fillColorArgb
                            )
                            else -> old.fill
                        },
                        stroke = op.stroke ?: old.stroke,
                        shadow = op.shadow ?: old.shadow,
                        shape = old.shape.copy(
                            shapeType = op.shapeType ?: old.shape.shapeType,
                            width = (op.width ?: old.shape.width).coerceIn(2f, 8000f),
                            height = (op.height ?: old.shape.height).coerceIn(2f, 8000f),
                            cornerRadius = (op.cornerRadius ?: old.shape.cornerRadius).coerceIn(0f, 1000f)
                        ),
                        text = old.text.copy(
                            text = op.text ?: old.text.text,
                            fontSizeSp = (op.fontSizeSp ?: old.text.fontSizeSp).coerceIn(8f, 400f)
                        ),
                        visible = op.visible ?: old.visible,
                        locked = op.locked ?: old.locked,
                        parentId = op.parentId ?: old.parentId,
                        isClippingMask = op.isClippingMask ?: old.isClippingMask
                    )
                    val layerError = validateLayer(updated, project, existingAssetIds)
                    if (layerError != null) {
                        return DraftValidationResult.Invalid("Op #$stepNum: $layerError")
                    }
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = updated
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.RemoveLayer -> {
                    if (project.layers.none { it.id == op.layerId }) {
                        return DraftValidationResult.Invalid("Op #$stepNum: cannot remove unknown layer '${op.layerId}'.")
                    }
                    val remaining = project.layers
                        .filterNot { it.id == op.layerId }
                        .map { if (it.parentId == op.layerId) it.copy(parentId = null) else it }
                    project = project.copy(layers = remaining)
                }

                is AiPatchOp.ReorderLayers -> {
                    val byId = project.layers.associateBy { it.id }
                    if (op.orderedLayerIds.size != project.layers.size ||
                        op.orderedLayerIds.toSet() != byId.keys
                    ) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer reorder list must contain every existing layer once.")
                    }
                    project = project.copy(layers = op.orderedLayerIds.mapNotNull { byId[it] })
                }

                is AiPatchOp.SetLayerTiming -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' not found.")
                    }
                    if (op.startTimeMs < 0L || op.endTimeMs <= op.startTimeMs) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer timing ${op.startTimeMs}..${op.endTimeMs}ms is invalid.")
                    }
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = mutable[idx].copy(startTimeMs = op.startTimeMs, endTimeMs = op.endTimeMs)
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.UpsertKeyframe -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' not found for keyframe.")
                    }
                    val layer = project.layers[idx]
                    if (op.keyframe.timeMs < 0L || op.keyframe.timeMs > maxOf(project.durationMs, layer.endTimeMs)) {
                        return DraftValidationResult.Invalid("Op #$stepNum: keyframe time ${op.keyframe.timeMs}ms is out of project bounds.")
                    }
                    val filtered = layer.keyframes.filterNot {
                        it.id == op.keyframe.id ||
                            (it.propertyKey == op.keyframe.propertyKey && it.timeMs == op.keyframe.timeMs)
                    }
                    if (filtered.size >= MAX_KEYFRAMES_PER_LAYER) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer keyframe limit ($MAX_KEYFRAMES_PER_LAYER) reached.")
                    }
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = layer.copy(keyframes = (filtered + op.keyframe).sortedBy { it.timeMs })
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.RemoveKeyframe -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' not found.")
                    }
                    val layer = project.layers[idx]
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = layer.copy(keyframes = layer.keyframes.filterNot { it.id == op.keyframeId })
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.AddEffect -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' not found for effect.")
                    }
                    val layer = project.layers[idx]
                    if (layer.effects.size >= MAX_EFFECTS_PER_LAYER) {
                        return DraftValidationResult.Invalid("Op #$stepNum: max effects ($MAX_EFFECTS_PER_LAYER) reached on layer '${layer.name}'.")
                    }
                    if (layer.effects.any { it.id == op.effect.id }) {
                        return DraftValidationResult.Invalid("Op #$stepNum: duplicate effect instance id '${op.effect.id}'.")
                    }
                    val def = EffectCatalog.byId(op.effect.effectId)
                        ?: return DraftValidationResult.Invalid("Op #$stepNum: unknown effect '${op.effect.effectId}'.")
                    val clamped = clampEffectParams(def.presetUnderlyingId ?: def.id, op.effect.params)
                    val cleanEffect = op.effect.copy(
                        effectId = def.presetUnderlyingId ?: def.id,
                        displayName = op.effect.displayName.ifBlank { def.name },
                        params = clamped
                    )
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = layer.copy(effects = layer.effects + cleanEffect)
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.UpdateEffect -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' not found.")
                    }
                    val layer = project.layers[idx]
                    val eIdx = layer.effects.indexOfFirst { it.id == op.effectInstanceId }
                    if (eIdx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: effect instance '${op.effectInstanceId}' not found.")
                    }
                    val oldEff = layer.effects[eIdx]
                    val merged = oldEff.params.toMutableMap().apply { putAll(op.params) }
                    val clamped = clampEffectParams(oldEff.effectId, merged)
                    val mutableEffs = layer.effects.toMutableList()
                    mutableEffs[eIdx] = oldEff.copy(
                        enabled = op.enabled ?: oldEff.enabled,
                        params = clamped
                    )
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = layer.copy(effects = mutableEffs)
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.RemoveEffect -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' not found.")
                    }
                    val layer = project.layers[idx]
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = layer.copy(effects = layer.effects.filterNot { it.id == op.effectInstanceId })
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.ReorderEffects -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' not found.")
                    }
                    val layer = project.layers[idx]
                    val byId = layer.effects.associateBy { it.id }
                    if (op.orderedEffectIds.size != layer.effects.size ||
                        op.orderedEffectIds.toSet() != byId.keys
                    ) {
                        return DraftValidationResult.Invalid("Op #$stepNum: effect reorder list must match existing effect ids.")
                    }
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = layer.copy(effects = op.orderedEffectIds.mapNotNull { byId[it] })
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.SetAsset -> {
                    val idx = project.layers.indexOfFirst { it.id == op.layerId }
                    if (idx < 0) {
                        return DraftValidationResult.Invalid("Op #$stepNum: layer '${op.layerId}' not found.")
                    }
                    if (!existingAssetIds.contains(op.assetId)) {
                        return DraftValidationResult.Invalid("Op #$stepNum: asset '${op.assetId}' does not exist in project.")
                    }
                    val mutable = project.layers.toMutableList()
                    mutable[idx] = mutable[idx].copy(assetId = op.assetId)
                    project = project.copy(layers = mutable)
                }

                is AiPatchOp.AddMarker -> {
                    if (op.marker.timeMs < 0L || op.marker.timeMs > project.durationMs) {
                        return DraftValidationResult.Invalid("Op #$stepNum: marker time ${op.marker.timeMs}ms is outside project duration.")
                    }
                    if (project.markers.any { it.id == op.marker.id }) {
                        return DraftValidationResult.Invalid("Op #$stepNum: duplicate marker id '${op.marker.id}'.")
                    }
                    project = project.copy(markers = (project.markers + op.marker).sortedBy { it.timeMs })
                }
            }
        }

        // Verify no parent cycles across entire layer graph
        val cycleErr = checkParentCycles(project.layers)
        if (cycleErr != null) {
            return DraftValidationResult.Invalid(cycleErr)
        }

        val versionEntry = AiVersionEntry(
            prompt = userPrompt,
            timestampMs = System.currentTimeMillis(),
            changeCount = draft.operations.size,
            summary = draft.userSummary,
            snapshotJson = beforeSnapshot
        )
        project = project.copy(
            revision = current.revision + 1,
            lastOpenedAtMs = System.currentTimeMillis(),
            aiHistory = (listOf(versionEntry) + project.aiHistory).take(40)
        )
        return DraftValidationResult.Valid(project, draft.operations.size)
    }

    private fun validateLayer(
        layer: LayerNode,
        project: ProjectDocument,
        existingAssetIds: Set<String>
    ): String? {
        if (layer.startTimeMs < 0L || layer.endTimeMs <= layer.startTimeMs) {
            return "layer '${layer.name}' has invalid timing (${layer.startTimeMs}..${layer.endTimeMs}ms)."
        }
        if (layer.assetId != null && !existingAssetIds.contains(layer.assetId)) {
            return "layer '${layer.name}' references missing asset '${layer.assetId}'."
        }
        if (layer.parentId == layer.id) {
            return "layer '${layer.name}' cannot parent itself."
        }
        val effIds = mutableSetOf<String>()
        for (eff in layer.effects) {
            if (!effIds.add(eff.id)) {
                return "duplicate effect id '${eff.id}' on layer '${layer.name}'."
            }
            if (EffectCatalog.byId(eff.effectId) == null) {
                return "unknown effect '${eff.effectId}' on layer '${layer.name}'."
            }
        }
        if (!layer.x.isFinite() || !layer.y.isFinite() || !layer.opacity.isFinite()) {
            return "non-finite numeric values on layer '${layer.name}'."
        }
        if (layer.parentId != null && project.layers.none { it.id == layer.parentId } && layer.parentId != layer.id) {
            // Allow if another op added parent earlier; already validated by project.layers
        }
        return null
    }

    private fun checkParentCycles(layers: List<LayerNode>): String? {
        val byId = layers.associateBy { it.id }
        for (layer in layers) {
            val visited = mutableSetOf<String>()
            var cur: String? = layer.id
            while (cur != null) {
                if (!visited.add(cur)) {
                    return "Parent cycle detected involving layer '${byId[cur]?.name ?: cur}'."
                }
                cur = byId[cur]?.parentId
            }
        }
        return null
    }

    private fun clampEffectParams(
        effectId: String,
        params: Map<String, EffectParamValue>
    ): Map<String, EffectParamValue> {
        val defs = EffectCatalog.paramsFor(effectId).associateBy { it.id }
        val result = mutableMapOf<String, EffectParamValue>()
        defs.forEach { (id, def) ->
            val provided = params[id]
            result[id] = when (def) {
                is EffectParamDef.FloatParam -> {
                    val raw = (provided as? EffectParamValue.FloatVal)?.value ?: def.default
                    EffectParamValue.FloatVal(raw.coerceIn(def.min, def.max))
                }
                is EffectParamDef.ColorParam -> {
                    val raw = (provided as? EffectParamValue.ColorVal)?.argb ?: def.defaultArgb
                    EffectParamValue.ColorVal(raw)
                }
                is EffectParamDef.BoolParam -> {
                    val raw = (provided as? EffectParamValue.BoolVal)?.value ?: def.default
                    EffectParamValue.BoolVal(raw)
                }
                is EffectParamDef.EnumParam -> {
                    val raw = (provided as? EffectParamValue.EnumVal)?.value ?: def.default
                    val valid = if (def.options.contains(raw)) raw else def.default
                    EffectParamValue.EnumVal(valid)
                }
                is EffectParamDef.PointParam -> {
                    val pt = provided as? EffectParamValue.PointVal
                    EffectParamValue.PointVal(
                        (pt?.x ?: def.defaultX).coerceIn(0f, 1f),
                        (pt?.y ?: def.defaultY).coerceIn(0f, 1f)
                    )
                }
            }
        }
        return result
    }
}
