package com.example.model

import java.util.UUID

enum class LayerType {
    SHAPE,
    TEXT,
    IMAGE,
    VIDEO,
    AUDIO,
    GROUP,
    NULL,
    VECTOR,
    CAMERA
}

enum class ShapeType(val label: String) {
    CIRCLE("Circle"),
    ROUNDED_SQUARE("Rounded Square"),
    PLUS("Plus"),
    ARC_RING("Arc Ring"),
    TRIANGLE("Triangle"),
    SPEECH_BUBBLE("Speech Bubble"),
    SQUARE("Square"),
    PIE("Pie"),
    HEXAGON("Hexagon"),
    FLOWER("Flower"),
    ARROW("Arrow"),
    TRAPEZOID("Trapezoid"),
    CRESCENT("Crescent"),
    LINE("Line"),
    ROUNDED_RECT("Rounded Rect"),
    STAR("Star"),
    DIAGONAL_LINE("Diagonal Line"),
    PILL("Pill"),
    L_SHAPE("L-Shape"),
    RECTANGLE("Rectangle"),
    VECTOR_ARROW("Pointer Arrow"),
    PENTAGON("Pentagon"),
    OCTAGON("Octagon"),
    HEART("Heart"),
    DIAMOND("Diamond"),
    CLOUD("Cloud"),
    CROSS_OUTLINE("Crosshair"),
    FRAME("Frame"),
    WAVE("Wave"),
    GEAR("Gear"),
    SPIRAL("Spiral"),
    LIGHTNING("Bolt"),
    SHIELD("Shield"),
    BADGE("Badge"),
    RING("Ring"),
    SEMICIRCLE("Semicircle"),
    PARALLELOGRAM("Parallelogram"),
    CHEVRON("Chevron"),
    DOUBLE_ARROW("Double Arrow"),
    LEAF("Leaf"),
    DROPLET("Droplet"),
    SUNBURST("Sunburst")
}

enum class BlendModeType(val label: String, val group: String) {
    NORMAL("Normal", "Normal"),
    DARKEN("Darken", "Darken"),
    MULTIPLY("Multiply", "Darken"),
    COLOR_BURN("Color Burn", "Darken"),
    LINEAR_BURN("Linear Burn", "Darken"),
    LIGHTEN("Lighten", "Lighten"),
    SCREEN("Screen", "Lighten"),
    COLOR_DODGE("Color Dodge", "Lighten"),
    ADD("Add", "Lighten"),
    OVERLAY("Overlay", "Contrast"),
    SOFT_LIGHT("Soft Light", "Contrast"),
    HARD_LIGHT("Hard Light", "Contrast"),
    DIFFERENCE("Difference", "Difference"),
    EXCLUSION("Exclusion", "Difference"),
    MASK_SUBTRACT("Mask Subtract", "Mask")
}

enum class FillType {
    NONE,
    SOLID,
    GRADIENT,
    PATTERN
}

enum class GradientType {
    LINEAR,
    RADIAL,
    SWEEP
}

enum class PatternKind {
    CHECKER,
    STRIPES,
    DOTS,
    GRID
}

enum class StrokeCapStyle {
    BUTT,
    ROUND,
    SQUARE
}

enum class StrokeJoinStyle {
    MITER,
    ROUND,
    BEVEL
}

enum class EasingPreset(val label: String) {
    LINEAR("Linear"),
    EASE_IN("Ease In"),
    EASE_OUT("Ease Out"),
    EASE_IN_OUT("Ease In-Out"),
    BOUNCE("Bounce"),
    ELASTIC("Elastic"),
    CYCLIC("Cyclic"),
    STEPS("Steps"),
    OVERSHOOT("Overshoot"),
    CUSTOM("Custom Bezier")
}

data class EasingSpec(
    val preset: EasingPreset = EasingPreset.EASE_IN_OUT,
    val x1: Float = 0.42f,
    val y1: Float = 0.0f,
    val x2: Float = 0.58f,
    val y2: Float = 1.0f,
    val paramA: Float = 1.0f,
    val paramB: Float = 4.0f
)

data class GradientStop(
    val position: Float,
    val colorArgb: Long
)

data class FillSpec(
    val type: FillType = FillType.SOLID,
    val solidColorArgb: Long = 0xFFC56F8D,
    val gradientType: GradientType = GradientType.LINEAR,
    val gradientAngleDeg: Float = 45f,
    val gradientStops: List<GradientStop> = listOf(
        GradientStop(0f, 0xFF101218),
        GradientStop(1f, 0xFFFFFFFF)
    ),
    val patternKind: PatternKind = PatternKind.CHECKER,
    val patternPrimaryArgb: Long = 0xFFFFFFFF,
    val patternSecondaryArgb: Long = 0xFF242635,
    val patternScale: Float = 1f
)

data class StrokeSpec(
    val enabled: Boolean = false,
    val colorArgb: Long = 0xFFFFFFFF,
    val width: Float = 4f,
    val cap: StrokeCapStyle = StrokeCapStyle.ROUND,
    val join: StrokeJoinStyle = StrokeJoinStyle.ROUND,
    val trimStart: Float = 0f,
    val trimEnd: Float = 1f,
    val borderInside: Boolean = false
)

data class ShadowSpec(
    val enabled: Boolean = false,
    val colorArgb: Long = 0xAA000000,
    val blurRadius: Float = 18f,
    val offsetX: Float = 0f,
    val offsetY: Float = 8f
)

data class ShapeSpec(
    val shapeType: ShapeType = ShapeType.CIRCLE,
    val width: Float = 200f,
    val height: Float = 200f,
    val cornerRadius: Float = 24f,
    val points: Int = 5,
    val innerRadiusRatio: Float = 0.48f
)

data class TextSpec(
    val text: String = "AI Motion",
    val fontSizeSp: Float = 64f,
    val letterSpacing: Float = 0f,
    val lineHeightMultiplier: Float = 1.2f,
    val align: Int = 0, // -1 left, 0 center, 1 right
    val bold: Boolean = true,
    val italic: Boolean = false
)

data class VectorPoint(
    val x: Float,
    val y: Float
)

data class VectorStrokePath(
    val points: List<VectorPoint>,
    val colorArgb: Long = 0xFFE9CC68,
    val width: Float = 8f,
    val closed: Boolean = false
)

data class AudioSpec(
    val volume: Float = 1f,
    val fadeInMs: Long = 0L,
    val fadeOutMs: Long = 0L,
    val sourceStartMs: Long = 0L,
    val muted: Boolean = false,
    val waveformSamples: List<Float> = emptyList()
)

data class CameraSpec(
    val zoom: Float = 1f,
    val focusDistance: Float = 0f,
    val blurAmount: Float = 0f,
    val fogAmount: Float = 0f,
    val fogColorArgb: Long = 0xFF141720
)

sealed interface KeyframeValue {
    data class NumberValue(val value: Float) : KeyframeValue
    data class ColorValue(val argb: Long) : KeyframeValue
}

data class Keyframe(
    val id: String = UUID.randomUUID().toString(),
    val propertyKey: String,
    val timeMs: Long,
    val value: KeyframeValue,
    val easing: EasingSpec = EasingSpec()
)

sealed interface EffectParamValue {
    data class FloatVal(val value: Float) : EffectParamValue
    data class ColorVal(val argb: Long) : EffectParamValue
    data class BoolVal(val value: Boolean) : EffectParamValue
    data class EnumVal(val value: String) : EffectParamValue
    data class PointVal(val x: Float, val y: Float) : EffectParamValue
}

data class EffectInstance(
    val id: String = UUID.randomUUID().toString(),
    val effectId: String,
    val displayName: String,
    val enabled: Boolean = true,
    val params: Map<String, EffectParamValue> = emptyMap()
)

data class LayerNode(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val type: LayerType,
    val startTimeMs: Long = 0L,
    val endTimeMs: Long = 5000L,
    val speed: Float = 1f,
    val x: Float = 540f,
    val y: Float = 960f,
    val z: Float = 0f,
    val width: Float = 200f,
    val height: Float = 200f,
    val rotationX: Float = 0f,
    val rotationY: Float = 0f,
    val rotationZ: Float = 0f,
    val scaleX: Float = 1f,
    val scaleY: Float = 1f,
    val skewX: Float = 0f,
    val skewY: Float = 0f,
    val pivotX: Float = 0f,
    val pivotY: Float = 0f,
    val opacity: Float = 1f,
    val blendMode: BlendModeType = BlendModeType.NORMAL,
    val flipHorizontal: Boolean = false,
    val fill: FillSpec = FillSpec(),
    val stroke: StrokeSpec = StrokeSpec(),
    val shadow: ShadowSpec = ShadowSpec(),
    val shape: ShapeSpec = ShapeSpec(),
    val text: TextSpec = TextSpec(),
    val vectorPaths: List<VectorStrokePath> = emptyList(),
    val audio: AudioSpec = AudioSpec(),
    val camera: CameraSpec = CameraSpec(),
    val assetId: String? = null,
    val visible: Boolean = true,
    val locked: Boolean = false,
    val isClippingMask: Boolean = false,
    val parentId: String? = null,
    val effects: List<EffectInstance> = emptyList(),
    val keyframes: List<Keyframe> = emptyList()
)

data class ProjectAsset(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val relativePath: String,
    val sha256: String,
    val mimeType: String,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L
)

data class TimelineMarker(
    val id: String = UUID.randomUUID().toString(),
    val timeMs: Long,
    val label: String = "Beat",
    val isBeat: Boolean = true
)

data class AiVersionEntry(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val timestampMs: Long,
    val changeCount: Int,
    val summary: String,
    val snapshotJson: String
)

data class ProjectDocument(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "Project 1",
    val width: Int = 1080,
    val height: Int = 1920,
    val fps: Int = 30,
    val durationMs: Long = 5000L,
    val backgroundColorArgb: Long = 0xFF000000,
    val revision: Int = 1,
    val pinned: Boolean = false,
    val lastOpenedAtMs: Long = System.currentTimeMillis(),
    val assets: List<ProjectAsset> = emptyList(),
    val markers: List<TimelineMarker> = emptyList(),
    val layers: List<LayerNode> = emptyList(),
    val aiHistory: List<AiVersionEntry> = emptyList()
)

data class ProjectSummary(
    val id: String,
    val name: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val durationMs: Long,
    val backgroundColorArgb: Long,
    val pinned: Boolean,
    val lastOpenedAtMs: Long,
    val layerCount: Int,
    val previewColorArgb: Long,
    val previewShape: ShapeType?
)

object PropertyKeys {
    const val X = "x"
    const val Y = "y"
    const val Z = "z"
    const val WIDTH = "width"
    const val HEIGHT = "height"
    const val ROTATION_X = "rotationX"
    const val ROTATION_Y = "rotationY"
    const val ROTATION_Z = "rotationZ"
    const val SCALE_X = "scaleX"
    const val SCALE_Y = "scaleY"
    const val SKEW_X = "skewX"
    const val SKEW_Y = "skewY"
    const val OPACITY = "opacity"
    const val FILL_COLOR = "fillColor"
    const val STROKE_COLOR = "strokeColor"
    const val STROKE_WIDTH = "strokeWidth"
    const val STROKE_TRIM_END = "strokeTrimEnd"
    const val CORNER_RADIUS = "cornerRadius"

    fun effectParam(effectInstanceId: String, paramId: String): String =
        "fx:$effectInstanceId:$paramId"
}
