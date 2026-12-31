package com.example

import com.example.ai.AiPromptClassifier
import com.example.ai.AiPromptComplexity
import com.example.ai.ProviderClients
import com.example.effects.EffectCatalog
import com.example.effects.KeyframeEvaluator
import com.example.effects.TimelineOperations
import com.example.model.AgentBuildMode
import com.example.model.AgentEffortLevel
import com.example.model.AnimationSpeed
import com.example.model.BuiltInProviderType
import com.example.model.EasingPreset
import com.example.model.EasingSpec
import com.example.model.EffectParamValue
import com.example.model.Keyframe
import com.example.model.KeyframeValue
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.ProjectDocument
import com.example.model.PropertyKeys
import com.example.ui.screens.editor.TimelineCoordinateMath
import com.example.ui.screens.editor.TimelineGestureController
import com.example.ui.screens.editor.TimelineGestureOwner
import com.example.ui.screens.editor.TrackHitZone
import com.example.ui.theme.AvailableAppThemes
import com.example.ui.theme.ClaudeWarmThemeColors
import com.example.ui.theme.StudioPalette
import com.example.ui.theme.themeById
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AiMotionCoreTest {

    @Test
    fun effectCatalogIsComprehensiveAndResolvable() {
        assertTrue("Expected 150+ effects, found ${EffectCatalog.all.size}", EffectCatalog.all.size >= 150)
        val beatGlow = EffectCatalog.byId("beat_glow")!!
        val inst = beatGlow.createInstance()
        assertEquals("beat_glow", inst.effectId)
        assertTrue(inst.params.containsKey("intensity"))
        assertEquals("motion_blur", EffectCatalog.byId("Motion Blur")?.id)
    }

    @Test
    fun keyframeEvaluatorInterpolatesPropertiesAndEffectParams() {
        val eff = EffectCatalog.byId("gaussian_blur")!!.createInstance("blur-1")
        val layer = LayerNode(
            id = "l1",
            name = "Shape",
            type = LayerType.SHAPE,
            effects = listOf(eff),
            keyframes = listOf(
                Keyframe(propertyKey = PropertyKeys.X, timeMs = 0L, value = KeyframeValue.NumberValue(100f), easing = EasingSpec(EasingPreset.LINEAR)),
                Keyframe(propertyKey = PropertyKeys.X, timeMs = 1000L, value = KeyframeValue.NumberValue(500f), easing = EasingSpec(EasingPreset.LINEAR)),
                Keyframe(propertyKey = PropertyKeys.effectParam("blur-1", "strength"), timeMs = 0L, value = KeyframeValue.NumberValue(0f), easing = EasingSpec(EasingPreset.LINEAR)),
                Keyframe(propertyKey = PropertyKeys.effectParam("blur-1", "strength"), timeMs = 1000L, value = KeyframeValue.NumberValue(40f), easing = EasingSpec(EasingPreset.LINEAR))
            )
        )
        val midState = KeyframeEvaluator.evaluateLayer(layer, 500L)
        assertEquals(300f, midState.x, 1f)

        val midParams = KeyframeEvaluator.evaluateEffectParams(layer, eff, 500L)
        val blurStrength = (midParams["strength"] as EffectParamValue.FloatVal).value
        assertEquals(20f, blurStrength, 0.5f)
    }

    @Test
    fun easingCurvesCoverAllPresetsWithinExpectedBounds() {
        EasingPreset.entries.forEach { preset ->
            val spec = EasingSpec(preset)
            assertEquals(0f, KeyframeEvaluator.sampleEasing(spec, 0f), 0.05f)
            if (preset != EasingPreset.CYCLIC && preset != EasingPreset.STEPS) {
                assertEquals(1f, KeyframeEvaluator.sampleEasing(spec, 1f), 0.05f)
            }
        }
    }

    @Test
    fun buildModesAndAnimationSpeedsMatchRedesignSpec() {
        assertEquals(listOf(AgentBuildMode.BUILD, AgentBuildMode.PLAN), AgentBuildMode.entries)
        assertTrue(AnimationSpeed.FAST.scale < AnimationSpeed.NORMAL.scale)
        assertTrue(AnimationSpeed.NORMAL.scale < AnimationSpeed.SLOW.scale)
    }

    @Test
    fun modelEffortDetectionDependsOnModelAndApiDetails() {
        assertEquals(
            AgentEffortLevel.entries.toList(),
            ProviderClients.inferSupportedEfforts(BuiltInProviderType.GOOGLE_BUILTIN, "gemini-4-hydrogen")
        )
        assertTrue(
            ProviderClients.inferSupportedEfforts(BuiltInProviderType.GOOGLE_BUILTIN, "gemini-3.5-flash-lite").isEmpty()
        )
        assertTrue(
            ProviderClients.inferSupportedEfforts(BuiltInProviderType.OPENAI, "gpt-4o").isEmpty()
        )
        assertEquals(
            AgentEffortLevel.entries.toList(),
            ProviderClients.inferSupportedEfforts(BuiltInProviderType.OPENAI, "o4-mini")
        )
        assertEquals(
            AgentEffortLevel.entries.toList(),
            ProviderClients.inferSupportedEffortsFromCapabilities(
                type = BuiltInProviderType.CUSTOM,
                modelId = "my-custom-model",
                supportedParameters = listOf("temperature", "reasoning")
            )
        )
    }

    @Test
    fun timelineKeyframesAutoUpdateMoveAndDeleteCorrectly() {
        var circle = LayerNode(
            id = "circle-1",
            name = "Circle 1",
            type = LayerType.SHAPE,
            startTimeMs = 0L,
            endTimeMs = 150_000L,
            x = 100f
        )
        // Add first linear keyframe at 1000ms (X = 100)
        val (withFirst, firstKf) = TimelineOperations.addOrUpdateKeyframe(
            layer = circle,
            propertyKey = PropertyKeys.X,
            timeMs = 1000L,
            value = KeyframeValue.NumberValue(100f),
            easing = EasingSpec(EasingPreset.LINEAR)
        )
        circle = withFirst

        // Changing animated property at 3000ms auto-inserts second keyframe (X = 300)
        circle = TimelineOperations.updateAnimatedFloatProperties(
            layer = circle,
            updates = mapOf(PropertyKeys.X to 300f),
            timeMs = 3000L
        )
        assertEquals(2, circle.keyframes.size)
        // Evaluating halfway (2000ms) yields smoothly interpolated midpoint
        assertEquals(200f, KeyframeEvaluator.evaluateLayer(circle, 2000L).x, 1f)
        // Interactive edit at 3000ms updates keyframe rather than snapping back
        circle = TimelineOperations.updateAnimatedFloatProperties(
            layer = circle,
            updates = mapOf(PropertyKeys.X to 450f),
            timeMs = 3000L
        )
        assertEquals(2, circle.keyframes.size)
        assertEquals(450f, KeyframeEvaluator.evaluateLayer(circle, 3000L).x, 0.5f)

        // Works beyond 100s project boundary too
        val (at120sLayer, _) = TimelineOperations.addOrUpdateKeyframe(
            layer = circle,
            propertyKey = PropertyKeys.X,
            timeMs = 120_000L,
            value = KeyframeValue.NumberValue(600f),
            easing = EasingSpec(EasingPreset.LINEAR)
        )
        assertEquals(600f, KeyframeEvaluator.evaluateLayer(at120sLayer, 120_000L).x, 0.5f)

        // Move and delete keyframe
        val moved = TimelineOperations.moveKeyframe(at120sLayer, firstKf.id, 1500L, 150_000L)
        assertEquals(1500L, moved.keyframes.first { it.id == firstKf.id }.timeMs)
        val deleted = TimelineOperations.deleteKeyframe(moved, firstKf.id)
        assertTrue(deleted.keyframes.none { it.id == firstKf.id })
    }

    @Test
    fun timelineClipMoveTrimSplitAndGroupAlignPreserveTiming() {
        val eff = EffectCatalog.byId("gaussian_blur")!!.createInstance("blur-1")
        val a = LayerNode(
            id = "a",
            name = "Circle 1",
            type = LayerType.SHAPE,
            startTimeMs = 1000L,
            endTimeMs = 3000L,
            effects = listOf(eff),
            keyframes = listOf(
                Keyframe(propertyKey = PropertyKeys.X, timeMs = 1000L, value = KeyframeValue.NumberValue(0f), easing = EasingSpec(EasingPreset.LINEAR)),
                Keyframe(propertyKey = PropertyKeys.X, timeMs = 3000L, value = KeyframeValue.NumberValue(200f), easing = EasingSpec(EasingPreset.LINEAR)),
                Keyframe(propertyKey = PropertyKeys.effectParam("blur-1", "strength"), timeMs = 1000L, value = KeyframeValue.NumberValue(0f)),
                Keyframe(propertyKey = PropertyKeys.effectParam("blur-1", "strength"), timeMs = 3000L, value = KeyframeValue.NumberValue(20f))
            )
        )
        val b = LayerNode(
            id = "b",
            name = "Rect 1",
            type = LayerType.SHAPE,
            startTimeMs = 1500L,
            endTimeMs = 2500L
        )

        // Move clip preserves duration & shifts keyframes
        val movedA = TimelineOperations.moveLayerClip(a, 2000L, 10_000L)
        assertEquals(2000L, movedA.startTimeMs)
        assertEquals(4000L, movedA.endTimeMs)
        assertEquals(2000L, movedA.keyframes.first { it.propertyKey == PropertyKeys.X }.timeMs)
        assertEquals(4000L, movedA.keyframes.last { it.propertyKey == PropertyKeys.X }.timeMs)

        // Edge trims
        val trimmedStart = TimelineOperations.trimLayerEdgeStart(a, 1400L)
        assertEquals(1400L, trimmedStart.startTimeMs)
        assertEquals(3000L, trimmedStart.endTimeMs)
        val trimmedEnd = TimelineOperations.trimLayerEdgeEnd(a, 2600L, 10_000L)
        assertEquals(1000L, trimmedEnd.startTimeMs)
        assertEquals(2600L, trimmedEnd.endTimeMs)

        // Split preserves boundary interpolation and creates distinct right clip
        val doc = ProjectDocument(name = "Test", durationMs = 10_000L, layers = listOf(a, b))
        val (splitDoc, newRightIds) = TimelineOperations.splitSelectedAtPlayhead(doc, setOf("a"), 2000L)
        assertEquals(1, newRightIds.size)
        val leftClip = splitDoc.layers.first { it.id == "a" }
        val rightClip = splitDoc.layers.first { it.id in newRightIds }
        assertEquals(1000L, leftClip.startTimeMs)
        assertEquals(2000L, leftClip.endTimeMs)
        assertEquals(2000L, rightClip.startTimeMs)
        assertEquals(3000L, rightClip.endTimeMs)
        assertEquals(100f, KeyframeEvaluator.evaluateLayer(leftClip, 2000L).x, 1f)
        assertEquals(100f, KeyframeEvaluator.evaluateLayer(rightClip, 2000L).x, 1f)

        // Multi-select Shift Start preserves relative spacing
        val shiftedDoc = TimelineOperations.shiftSelectedStartToPlayhead(doc, setOf("a", "b"), 3000L)
        assertEquals(3000L, shiftedDoc.layers.first { it.id == "a" }.startTimeMs)
        assertEquals(3500L, shiftedDoc.layers.first { it.id == "b" }.startTimeMs)
        assertEquals(4500L, shiftedDoc.layers.first { it.id == "b" }.endTimeMs)

        // Multi-select Cascade places clips back-to-back preserving durations
        val cascadedDoc = TimelineOperations.cascadeSelectedSequentially(doc, setOf("a", "b"))
        val casA = cascadedDoc.layers.first { it.id == "a" }
        val casB = cascadedDoc.layers.first { it.id == "b" }
        assertEquals(1000L, casA.startTimeMs)
        assertEquals(3000L, casA.endTimeMs)
        assertEquals(3000L, casB.startTimeMs)
        assertEquals(4000L, casB.endTimeMs)

        // Multi-select Align Left & Align Right
        val alignedLeft = TimelineOperations.alignSelectedLeft(doc, setOf("a", "b"), 0L)
        assertEquals(1000L, alignedLeft.layers.first { it.id == "a" }.startTimeMs)
        assertEquals(1000L, alignedLeft.layers.first { it.id == "b" }.startTimeMs)
        assertEquals(2000L, alignedLeft.layers.first { it.id == "b" }.endTimeMs)

        val alignedRight = TimelineOperations.alignSelectedRight(doc, setOf("a", "b"), 0L)
        assertEquals(3000L, alignedRight.layers.first { it.id == "a" }.endTimeMs)
        assertEquals(3000L, alignedRight.layers.first { it.id == "b" }.endTimeMs)
        assertEquals(2000L, alignedRight.layers.first { it.id == "b" }.startTimeMs)
    }

    @Test
    fun strictPaletteIsTheOnlyTheme() {
        assertEquals(ClaudeWarmThemeColors.id, AvailableAppThemes.first().id)
        assertEquals(ClaudeWarmThemeColors, themeById("unknown_theme_id"))
        assertEquals(ClaudeWarmThemeColors, themeById("claude_paper"))
        assertEquals(1, AvailableAppThemes.size)
        assertFalse(ClaudeWarmThemeColors.isLight)
        assertEquals(StudioPalette.MainBg, ClaudeWarmThemeColors.gutter)
        assertEquals(StudioPalette.Accent, ClaudeWarmThemeColors.accent)
    }

    @Test
    fun timelinePanAndRepositionMathClampAndSnapCleanly() {
        val pxPerMs = 0.1f // 100px per second

        // Swipe left advances viewCenterMs; swipe right rewinds and clamps to bounds
        assertEquals(3000L, TimelineCoordinateMath.panViewCenter(2000L, -100f, pxPerMs, 10_000L))
        assertEquals(1000L, TimelineCoordinateMath.panViewCenter(2000L, 100f, pxPerMs, 10_000L))
        assertEquals(0L, TimelineCoordinateMath.panViewCenter(500L, 400f, pxPerMs, 10_000L))
        assertEquals(10_000L, TimelineCoordinateMath.panViewCenter(9500L, -400f, pxPerMs, 10_000L))

        // Horizontal layer reposition moves 2s -> 5s preserving 3s duration
        val movedStart = TimelineCoordinateMath.repositionLayerStart(
            initialStartMs = 2000L,
            spanMs = 3000L,
            totalDragPx = 300f,
            pxPerMs = pxPerMs,
            maxDurationMs = 10_000L,
            playheadMs = 0L,
            snapToleranceMs = 0L
        )
        assertEquals(5000L, movedStart)

        // Clamps so end does not exceed durationMs (10s - 3s = 7s max start)
        val clampedStart = TimelineCoordinateMath.repositionLayerStart(
            initialStartMs = 5000L,
            spanMs = 3000L,
            totalDragPx = 500f,
            pxPerMs = pxPerMs,
            maxDurationMs = 10_000L,
            playheadMs = 0L,
            snapToleranceMs = 0L
        )
        assertEquals(7000L, clampedStart)

        // Snaps gently near playhead
        val snappedStart = TimelineCoordinateMath.repositionLayerStart(
            initialStartMs = 2000L,
            spanMs = 3000L,
            totalDragPx = 197f, // ~3970ms, within 45ms of 4000ms playhead
            pxPerMs = pxPerMs,
            maxDurationMs = 10_000L,
            playheadMs = 4000L,
            snapToleranceMs = 45L
        )
        assertEquals(4000L, snappedStart)
    }

    @Test
    fun trackHitTestingPriorityAndGestureControllerExclusionWork() {
        val kfCenters = listOf(Triple("kf-1", 2000L, 120f))

        // Keyframe wins even when close to left edge
        val kfHit = TimelineCoordinateMath.hitTestTrackZone(
            localX = 122f,
            clipLeftPx = 100f,
            clipRightPx = 300f,
            edgeHandleWidthPx = 28f,
            edgeOutsideSlopPx = 14f,
            keyframeTouchRadiusPx = 16f,
            keyframeCenters = kfCenters
        )
        assertEquals(TrackHitZone.KeyframeHit("kf-1", 2000L), kfHit)

        assertEquals(
            TrackHitZone.LeftEdge,
            TimelineCoordinateMath.hitTestTrackZone(96f, 100f, 300f, 24f, 12f, 12f, emptyList())
        )
        assertEquals(
            TrackHitZone.RightEdge,
            TimelineCoordinateMath.hitTestTrackZone(306f, 100f, 300f, 24f, 12f, 12f, emptyList())
        )
        assertEquals(
            TrackHitZone.ClipBody,
            TimelineCoordinateMath.hitTestTrackZone(200f, 100f, 300f, 24f, 12f, 12f, emptyList())
        )
        assertEquals(
            TrackHitZone.EmptyTrack,
            TimelineCoordinateMath.hitTestTrackZone(40f, 100f, 300f, 24f, 12f, 12f, emptyList())
        )

        // Exclusive gesture ownership
        val controller = TimelineGestureController()
        assertTrue(controller.tryClaim(TimelineGestureOwner.REPOSITIONING_LAYER, "layer-1"))
        assertFalse(controller.tryClaim(TimelineGestureOwner.REORDERING_LAYER, "layer-1"))
        assertFalse(controller.tryClaim(TimelineGestureOwner.PANNING_TIMELINE))
        assertTrue(controller.isOwnedBy(TimelineGestureOwner.REPOSITIONING_LAYER, "layer-1"))
        controller.release(TimelineGestureOwner.PANNING_TIMELINE) // wrong owner cannot release
        assertTrue(controller.isOwnedBy(TimelineGestureOwner.REPOSITIONING_LAYER, "layer-1"))
        controller.release(TimelineGestureOwner.REPOSITIONING_LAYER)
        assertTrue(controller.tryClaim(TimelineGestureOwner.PANNING_TIMELINE))
    }

    @Test
    fun aiPromptClassifierRoutesSimpleAndComplexPromptsAccurately() {
        assertEquals(AiPromptComplexity.SIMPLE, AiPromptClassifier.classify("Add a pink circle", AgentBuildMode.BUILD))
        assertEquals(AiPromptComplexity.SIMPLE, AiPromptClassifier.classify("Change color to blue", AgentBuildMode.BUILD))
        assertEquals(AiPromptComplexity.SIMPLE, AiPromptClassifier.classify("Delete Circle 1", AgentBuildMode.BUILD))
        assertEquals(AiPromptComplexity.SIMPLE, AiPromptClassifier.classify("Move it slightly right", AgentBuildMode.BUILD))
        assertEquals(AiPromptComplexity.SIMPLE, AiPromptClassifier.classify("Hide Text 1", AgentBuildMode.BUILD))

        assertEquals(AiPromptComplexity.COMPLEX, AiPromptClassifier.classify("Add a pink circle", AgentBuildMode.PLAN))
        assertEquals(AiPromptComplexity.COMPLEX, AiPromptClassifier.classify("Animate it bouncing with deep glow", AgentBuildMode.BUILD))
        assertEquals(AiPromptComplexity.COMPLEX, AiPromptClassifier.classify("Add a square and then move it left", AgentBuildMode.BUILD))
        assertEquals(
            AiPromptComplexity.COMPLEX,
            AiPromptClassifier.classify(
                "Create a clean title card with white serif text positioned near the upper center above a thin subtle horizontal divider line",
                AgentBuildMode.BUILD
            )
        )
    }

    @Test
    fun timelineUnifiedViewportAlignmentAndClampingPreventLeftOverflow() {
        val trackWidthPx = 290f
        val trackCenterX = trackWidthPx * 0.5f // 145f
        val pxPerMs = 0.096f // 96 px/sec

        // Case 1: viewCenterMs = 0ms, 5s clip (0..5000ms) -> raw width 480px > trackWidthPx 290px
        val tick0AtStart = TimelineCoordinateMath.projectTimeToX(0L, 0L, trackCenterX, pxPerMs)
        val clipLeftRaw0 = TimelineCoordinateMath.projectTimeToX(0L, 0L, trackCenterX, pxPerMs)
        val clipRightRaw0 = TimelineCoordinateMath.projectTimeToX(5000L, 0L, trackCenterX, pxPerMs)
        val visLeft0 = clipLeftRaw0.coerceIn(0f, trackWidthPx)
        val visRight0 = clipRightRaw0.coerceIn(0f, trackWidthPx)
        assertEquals(trackCenterX, tick0AtStart, 0.001f)
        assertEquals(tick0AtStart, visLeft0, 0.001f) // never shifts left of 00:00 or playhead
        assertEquals(trackWidthPx, visRight0, 0.001f) // clamped strictly inside track bounds

        // Case 2: viewCenterMs = 1000ms -> playhead at 145f, 00:00 tick at 49f
        val tick0At1s = TimelineCoordinateMath.projectTimeToX(0L, 1000L, trackCenterX, pxPerMs)
        val clipLeft1s = TimelineCoordinateMath.projectTimeToX(0L, 1000L, trackCenterX, pxPerMs).coerceIn(0f, trackWidthPx)
        assertEquals(tick0At1s, clipLeft1s, 0.001f)
        assertEquals(49f, clipLeft1s, 0.5f)

        // Case 3: viewCenterMs = 4500ms -> 00:00 offscreen left, 5000ms tick at 193f
        val tick5At4500 = TimelineCoordinateMath.projectTimeToX(5000L, 4500L, trackCenterX, pxPerMs)
        val clipLeft4500 = TimelineCoordinateMath.projectTimeToX(0L, 4500L, trackCenterX, pxPerMs).coerceIn(0f, trackWidthPx)
        val clipRight4500 = TimelineCoordinateMath.projectTimeToX(5000L, 4500L, trackCenterX, pxPerMs).coerceIn(0f, trackWidthPx)
        assertEquals(0f, clipLeft4500, 0.001f)
        assertEquals(tick5At4500, clipRight4500, 0.001f)
        assertEquals(193f, clipRight4500, 0.5f)
    }

    @Test
    fun timelineLayerSpeedScalesDurationAndKeyframesProportionally() {
        val base = LayerNode(
            id = "s1",
            name = "Circle",
            type = LayerType.SHAPE,
            startTimeMs = 1000L,
            endTimeMs = 3000L, // 2s span at 1x
            speed = 1f,
            keyframes = listOf(
                Keyframe(propertyKey = PropertyKeys.X, timeMs = 1000L, value = KeyframeValue.NumberValue(0f)),
                Keyframe(propertyKey = PropertyKeys.X, timeMs = 2000L, value = KeyframeValue.NumberValue(100f)),
                Keyframe(propertyKey = PropertyKeys.X, timeMs = 3000L, value = KeyframeValue.NumberValue(200f))
            )
        )

        // 2x speed halves duration (2s -> 1s) and scales keyframes
        val fast = TimelineOperations.setLayerSpeed(base, 2f, 10_000L)
        assertEquals(2f, fast.speed, 0.001f)
        assertEquals(1000L, fast.startTimeMs)
        assertEquals(2000L, fast.endTimeMs)
        assertEquals(1000L, fast.keyframes[0].timeMs)
        assertEquals(1500L, fast.keyframes[1].timeMs)
        assertEquals(2000L, fast.keyframes[2].timeMs)

        // Returning to 0.5x doubles original 2s span to 4s (1000..5000ms)
        val slow = TimelineOperations.setLayerSpeed(fast, 0.5f, 10_000L)
        assertEquals(0.5f, slow.speed, 0.001f)
        assertEquals(1000L, slow.startTimeMs)
        assertEquals(5000L, slow.endTimeMs)
        assertEquals(3000L, slow.keyframes[1].timeMs)
        assertEquals(5000L, slow.keyframes[2].timeMs)

        // Clamps within project bounds
        val clamped = TimelineOperations.setLayerSpeed(slow, 0.1f, 5500L)
        assertEquals(0.25f, clamped.speed, 0.001f)
        assertEquals(5500L, clamped.endTimeMs)
    }
}
