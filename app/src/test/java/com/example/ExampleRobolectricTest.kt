package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.AiPatchValidator
import com.example.data.DraftValidationResult
import com.example.effects.EffectCatalog
import com.example.model.AiPatchDraft
import com.example.model.AiPatchOp
import com.example.model.BlendModeType
import com.example.model.EffectParamValue
import com.example.model.FillSpec
import com.example.model.FillType
import com.example.model.GradientStop
import com.example.model.GradientType
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.ProjectDocument
import com.example.model.ProjectJsonCodec
import com.example.model.ShapeSpec
import com.example.model.ShapeType
import com.example.model.StrokeSpec
import com.example.model.TextSpec
import com.example.model.TimelineMarker
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("AI Motion", appName)
  }

  @Test
  fun `ai patch validator applies crud updates cleanly and prevents recursive history bloat`() {
    val base = ProjectDocument(id = "proj-audit", name = "Audit", durationMs = 5000L)

    // Step 1: Add circle and child text layer
    val draft1 = AiPatchDraft(
      planSummary = "Add circle and text",
      thoughts = emptyList(),
      userSummary = "Add circle and text",
      operations = listOf(
        AiPatchOp.AddLayer(
          LayerNode(
            id = "c1",
            name = "Pink Circle",
            type = LayerType.SHAPE,
            startTimeMs = 0L,
            endTimeMs = 5000L,
            shape = ShapeSpec(shapeType = ShapeType.CIRCLE, width = 300f, height = 300f)
          )
        ),
        AiPatchOp.AddLayer(
          LayerNode(
            id = "t1",
            name = "Label",
            type = LayerType.TEXT,
            startTimeMs = 0L,
            endTimeMs = 5000L,
            parentId = "c1",
            text = TextSpec(text = "Hello", fontSizeSp = 48f)
          )
        )
      )
    )
    val res1 = AiPatchValidator.validateAndApply(base, draft1, "Add circle and text")
    assertTrue(res1 is DraftValidationResult.Valid)
    val after1 = (res1 as DraftValidationResult.Valid).updatedProject
    assertEquals(2, after1.layers.size)
    assertEquals(1, after1.aiHistory.size)

    // Step 2: Update fill gradient, stroke, blendMode, effect, timing, marker, reorder
    val blurDef = EffectCatalog.byId("gaussian_blur")!!
    val blurInst = blurDef.createInstance("eff-1")
    val draft2 = AiPatchDraft(
      planSummary = "Style and blur circle",
      thoughts = emptyList(),
      userSummary = "Style and blur circle",
      operations = listOf(
        AiPatchOp.UpdateLayer(
          layerId = "c1",
          blendMode = BlendModeType.SCREEN,
          fill = FillSpec(
            type = FillType.GRADIENT,
            gradientType = GradientType.LINEAR,
            gradientAngleDeg = 90f,
            gradientStops = listOf(
              GradientStop(0f, 0xFFFF66AA),
              GradientStop(1f, 0xFF3366FF)
            )
          ),
          stroke = StrokeSpec(enabled = true, colorArgb = 0xFFFFFFFF, width = 8f)
        ),
        AiPatchOp.SetLayerTiming("c1", 500L, 4500L),
        AiPatchOp.AddEffect("c1", blurInst),
        AiPatchOp.UpdateEffect("c1", "eff-1", params = mapOf("strength" to EffectParamValue.FloatVal(18f))),
        AiPatchOp.AddMarker(TimelineMarker(id = "m1", timeMs = 1500L, label = "Drop")),
        AiPatchOp.ReorderLayers(listOf("t1", "c1"))
      )
    )
    val res2 = AiPatchValidator.validateAndApply(after1, draft2, "Style circle")
    assertTrue(res2 is DraftValidationResult.Valid)
    val after2 = (res2 as DraftValidationResult.Valid).updatedProject
    assertEquals(2, after2.aiHistory.size)

    // Verify newest snapshot has empty aiHistory array (no O(n^2) nesting)
    val snapJson = JSONObject(after2.aiHistory.first().snapshotJson)
    assertEquals(0, snapJson.getJSONArray("aiHistory").length())

    // Round-trip through ProjectJsonCodec
    val decoded = ProjectJsonCodec.decode(ProjectJsonCodec.encode(after2, pretty = false))
    assertEquals(listOf("t1", "c1"), decoded.layers.map { it.id })
    val c1 = decoded.layers.first { it.id == "c1" }
    assertEquals(BlendModeType.SCREEN, c1.blendMode)
    assertEquals(FillType.GRADIENT, c1.fill.type)
    assertTrue(c1.stroke.enabled)
    assertEquals(500L, c1.startTimeMs)
    assertEquals(4500L, c1.endTimeMs)
    assertEquals(1, c1.effects.size)
    assertEquals(18f, (c1.effects.first().params["strength"] as EffectParamValue.FloatVal).value, 0.01f)
    assertEquals(1, decoded.markers.size)

    // Step 3: Remove parent unparents child cleanly
    val remRes = AiPatchValidator.validateAndApply(
      after2,
      AiPatchDraft(
        planSummary = "Remove circle",
        thoughts = emptyList(),
        userSummary = "Remove circle",
        operations = listOf(AiPatchOp.RemoveLayer("c1"))
      ),
      "Remove circle"
    )
    assertTrue(remRes is DraftValidationResult.Valid)
    val afterRemove = (remRes as DraftValidationResult.Valid).updatedProject
    assertNull(afterRemove.layers.single { it.id == "t1" }.parentId)

    // Step 4: Reject unknown layer, unknown effect, and parent cycle
    val badLayer = AiPatchValidator.validateAndApply(
      after2,
      AiPatchDraft(
        planSummary = "Bad layer",
        thoughts = emptyList(),
        userSummary = "Bad layer",
        operations = listOf(AiPatchOp.RemoveLayer("missing-id"))
      ),
      "Delete missing"
    )
    assertTrue(badLayer is DraftValidationResult.Invalid)

    val cycle = AiPatchValidator.validateAndApply(
      after2,
      AiPatchDraft(
        planSummary = "Cycle",
        thoughts = emptyList(),
        userSummary = "Cycle",
        operations = listOf(AiPatchOp.UpdateLayer("c1", parentId = "t1"))
      ),
      "Make cycle"
    )
    assertTrue(cycle is DraftValidationResult.Invalid)
  }

  @Test
  fun `project json codec preserves layer speed with safe default`() {
    val doc = ProjectDocument(
      id = "spd-proj",
      name = "Speed Test",
      durationMs = 8000L,
      layers = listOf(
        LayerNode(id = "a1", name = "Audio 1", type = LayerType.AUDIO, speed = 1.5f),
        LayerNode(id = "s1", name = "Shape 1", type = LayerType.SHAPE, speed = 0.75f)
      )
    )
    val decoded = ProjectJsonCodec.decode(ProjectJsonCodec.encode(doc, pretty = false))
    assertEquals(1.5f, decoded.layers.first { it.id == "a1" }.speed, 0.001f)
    assertEquals(0.75f, decoded.layers.first { it.id == "s1" }.speed, 0.001f)
  }
}
