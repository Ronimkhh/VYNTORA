package com.example.effects

import com.example.model.EffectInstance
import com.example.model.EffectParamValue
import java.util.UUID

enum class EffectCategory(val title: String) {
    COLOR_LIGHT("Colour & Light"),
    GLOW_LIGHT("Glow & Light"),
    DRAWING_EDGE("Drawing & Edge"),
    BLUR("Blur"),
    DISTORTION_WARP("Distortion/Warp"),
    PROCEDURAL("Procedural"),
    THREE_D("3D"),
    MOVE_TRANSFORM("Move/Transform"),
    REPEAT("Repeat"),
    MATTE_MASK_KEY("Matte/Mask/Key"),
    OPACITY_VISIBILITY("Opacity/Visibility"),
    TEXT("Text"),
    OTHER("Other"),
    NEW("New"),
    AI("AI")
}

enum class EffectSupportLevel {
    FULL,
    APPROXIMATE
}

sealed interface EffectParamDef {
    val id: String
    val label: String
    val unit: String

    data class FloatParam(
        override val id: String,
        override val label: String,
        val min: Float,
        val max: Float,
        val default: Float,
        override val unit: String = ""
    ) : EffectParamDef

    data class ColorParam(
        override val id: String,
        override val label: String,
        val defaultArgb: Long,
        override val unit: String = "hex"
    ) : EffectParamDef

    data class BoolParam(
        override val id: String,
        override val label: String,
        val default: Boolean,
        override val unit: String = ""
    ) : EffectParamDef

    data class EnumParam(
        override val id: String,
        override val label: String,
        val options: List<String>,
        val default: String,
        override val unit: String = ""
    ) : EffectParamDef

    data class PointParam(
        override val id: String,
        override val label: String,
        val defaultX: Float = 0.5f,
        val defaultY: Float = 0.5f,
        override val unit: String = "uv"
    ) : EffectParamDef
}

data class EffectDefinition(
    val id: String,
    val name: String,
    val category: EffectCategory,
    val description: String,
    val params: List<EffectParamDef>,
    val isNew: Boolean = false,
    val isRecommended: Boolean = false,
    val isAiTag: Boolean = false,
    val supportLevel: EffectSupportLevel = EffectSupportLevel.FULL,
    val presetUnderlyingId: String? = null,
    val presetOverrides: Map<String, EffectParamValue> = emptyMap()
) {
    fun createInstance(instanceId: String = UUID.randomUUID().toString()): EffectInstance {
        val baseId = presetUnderlyingId ?: id
        val baseDef = if (presetUnderlyingId != null) {
            EffectCatalog.byId(presetUnderlyingId) ?: this
        } else {
            this
        }
        val defaults = baseDef.params.associate { def ->
            val v: EffectParamValue = when (def) {
                is EffectParamDef.FloatParam -> EffectParamValue.FloatVal(def.default)
                is EffectParamDef.ColorParam -> EffectParamValue.ColorVal(def.defaultArgb)
                is EffectParamDef.BoolParam -> EffectParamValue.BoolVal(def.default)
                is EffectParamDef.EnumParam -> EffectParamValue.EnumVal(def.default)
                is EffectParamDef.PointParam -> EffectParamValue.PointVal(def.defaultX, def.defaultY)
            }
            def.id to v
        }.toMutableMap()
        presetOverrides.forEach { (k, v) -> defaults[k] = v }
        return EffectInstance(
            id = instanceId,
            effectId = baseId,
            displayName = name,
            enabled = true,
            params = defaults
        )
    }
}
