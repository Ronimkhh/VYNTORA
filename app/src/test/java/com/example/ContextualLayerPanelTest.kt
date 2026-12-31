package com.example

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.model.LayerNode
import com.example.model.LayerType
import com.example.model.ProjectDocument
import com.example.ui.screens.editor.AlightTimelineWorkspace
import com.example.ui.theme.AiMotionTheme
import com.example.viewmodel.EditorToolPanel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ContextualLayerPanelTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun contextualPanelAdaptsByLayerTypeAndDisappearsWhenUnselected() {
        val shape = LayerNode(id = "shape1", name = "Rounded Rectangle 1", type = LayerType.SHAPE, startTimeMs = 0L, endTimeMs = 5000L)
        val image = LayerNode(id = "img1", name = "Photo 1", type = LayerType.IMAGE, startTimeMs = 0L, endTimeMs = 5000L)
        val video = LayerNode(id = "vid1", name = "Clip 1", type = LayerType.VIDEO, startTimeMs = 0L, endTimeMs = 5000L)
        val audio = LayerNode(id = "aud1", name = "Track 1", type = LayerType.AUDIO, startTimeMs = 0L, endTimeMs = 5000L)
        val project = ProjectDocument(id = "p1", name = "Test", durationMs = 5000L, layers = listOf(shape, image, video, audio))

        val selectedIdState = mutableStateOf<String?>(null)
        var lastOpenedTool: EditorToolPanel? = null

        composeRule.setContent {
            AiMotionTheme {
                AlightTimelineWorkspace(
                    project = project,
                    playheadMs = 2000L,
                    selectedLayerId = selectedIdState.value,
                    selectedLayerIds = emptySet(),
                    isSelectionMode = false,
                    selectedKeyframeRef = null,
                    activeTool = EditorToolPanel.NONE,
                    activeKeyframeProperty = "x",
                    isLockedByAi = false,
                    draggingLayerId = null,
                    onDraggingLayerChange = {},
                    onScrubPlayhead = { _, _ -> },
                    onEndFastGesture = {},
                    onToggleBookmarkAtTime = {},
                    onSelectLayer = { selectedIdState.value = it },
                    onEnterOrToggleSelection = {},
                    onClearSelection = { selectedIdState.value = null },
                    onToggleVisible = {},
                    onMoveLayerClipInTime = { _, _, _ -> },
                    onTrimLayerEdgeStart = { _, _, _ -> },
                    onTrimLayerEdgeEnd = { _, _, _ -> },
                    onMoveStackLive = { _, _ -> },
                    onOpenMenu = { _, _ -> },
                    onSelectKeyframe = { _, _ -> },
                    onMoveKeyframe = { _, _, _, _, _ -> },
                    onDeleteKeyframe = { _, _ -> },
                    onPrevKeyframe = {},
                    onNextKeyframe = {},
                    onTrimSelectedStart = {},
                    onSplitSelected = {},
                    onTrimSelectedEnd = {},
                    onShiftSelectedStartToPlayhead = {},
                    onExtendSelectedEndToPlayhead = {},
                    onAlignSelectedLeft = {},
                    onCascadeSelected = {},
                    onAlignSelectedRight = {},
                    onToggleMuteSelected = {},
                    onOpenTool = { lastOpenedTool = it },
                    onEditTextLayer = {},
                    onOpenAddLayer = {},
                    toolPanelContent = {}
                )
            }
        }

        // 1. Default unselected state: contextual panel completely absent, + FAB visible
        composeRule.onNodeWithTag("contextual_layer_editing_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("editor_add_layer_fab").assertIsDisplayed()

        // 2. Shape layer selected
        composeRule.runOnIdle { selectedIdState.value = "shape1" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contextual_layer_editing_panel").assertIsDisplayed()
        composeRule.onNodeWithTag("editor_add_layer_fab").assertDoesNotExist()
        composeRule.onNodeWithTag("ctx_tool_color").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_border").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_blend").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_move").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_edit_shape").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_presets").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_effects").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_action_mute").assertIsNotEnabled()
        composeRule.onNodeWithTag("ctx_tool_edit_shape").performClick()
        assertEquals(EditorToolPanel.EDIT_SHAPE, lastOpenedTool)

        // 3. Switch to Image layer
        composeRule.runOnIdle { selectedIdState.value = "img1" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ctx_tool_color").assertDoesNotExist()
        composeRule.onNodeWithTag("ctx_tool_edit_shape").assertDoesNotExist()
        composeRule.onNodeWithTag("ctx_tool_border").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_blend").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_move").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_presets").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_effects").assertIsDisplayed()

        // 4. Switch to Video layer
        composeRule.runOnIdle { selectedIdState.value = "vid1" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ctx_tool_audio").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_effects").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_action_mute").assertIsEnabled()

        // 5. Switch to Audio layer
        composeRule.runOnIdle { selectedIdState.value = "aud1" }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("ctx_tool_color").assertDoesNotExist()
        composeRule.onNodeWithTag("ctx_tool_border").assertDoesNotExist()
        composeRule.onNodeWithTag("ctx_tool_blend").assertDoesNotExist()
        composeRule.onNodeWithTag("ctx_tool_move").assertDoesNotExist()
        composeRule.onNodeWithTag("ctx_tool_effects").assertDoesNotExist()
        composeRule.onNodeWithTag("ctx_tool_audio").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_speed").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_tool_mute_toggle").assertIsDisplayed()
        composeRule.onNodeWithTag("ctx_action_mute").assertIsEnabled()

        // 6. Unselect -> panel completely removed, + FAB restored
        composeRule.runOnIdle { selectedIdState.value = null }
        composeRule.waitForIdle()
        assertNull(selectedIdState.value)
        composeRule.onNodeWithTag("contextual_layer_editing_panel").assertDoesNotExist()
        composeRule.onNodeWithTag("editor_add_layer_fab").assertIsDisplayed()
    }
}
