package com.example.ui.screens

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioButtonStyle
import com.example.ui.components.StudioProgressBar
import com.example.BuildConfig
import com.example.R
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioDivider
import com.example.ui.components.StudioTopBar
import com.example.ui.components.studioClickable
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.HomeIcons
import com.example.ui.icons.PanelIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette

enum class InfoPage { ABOUT, HELP, TUTORIAL, WHATS_NEW }

@Composable
fun InfoScreenHost(page: InfoPage, onBack: () -> Unit) {
    when (page) {
        InfoPage.ABOUT -> AboutScreen(onBack)
        InfoPage.HELP -> HelpScreen(onBack)
        InfoPage.TUTORIAL -> TutorialScreen(onBack)
        InfoPage.WHATS_NEW -> WhatsNewScreen(onBack)
    }
}

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val appName = stringResource(id = R.string.app_name)
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        StudioTopBar(title = "About", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppMark(size = 48.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(text = appName, style = AppText.ScreenTitle, color = StudioPalette.TextPrimary)
                    Text(
                        text = "Version ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                        style = AppText.Timecode,
                        color = StudioPalette.TextSecondary
                    )
                }
            }

            Spacer(Modifier.height(18.dp))
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                Text(text = "Motion editor", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "AI Motion is a timeline-based motion graphics editor. Compose layers, animate properties with keyframes, stack effects and export an MP4 — all on your device.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            }

            Spacer(Modifier.height(12.dp))
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                Text(text = "Credits and licences", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(8.dp))
                CreditRow("Interface, tokens and icon geometry", "Adapted from AbsentMotion under the Apache License 2.0; palette and motion tokens plus procedural effect thumbnails follow its UI metadata.")
                Spacer(Modifier.height(8.dp))
                CreditRow("Inter typeface", "Licensed under the SIL Open Font License 1.1.")
                Spacer(Modifier.height(8.dp))
                CreditRow("Monospace timecodes", "Rendered with the platform monospace family.")
                Spacer(Modifier.height(10.dp))
                StudioBadge(text = "Apache 2.0", color = StudioPalette.Accent)
            }

            Spacer(Modifier.height(12.dp))
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                Text(text = "Your data", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Projects, imported media and editor settings are stored locally on this device. Project files can be shared manually from the Home screen.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun CreditRow(title: String, detail: String) {
    Row {
        Column(Modifier.weight(1f)) {
            Text(text = title, style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            Text(text = detail, style = AppText.Secondary, color = StudioPalette.TextSecondary)
        }
    }
}

private data class HelpTopic(
    val icon: ImageVector,
    val title: String,
    val paragraphs: List<String>
)

private val helpTopics = listOf(
    HelpTopic(
        icon = HomeIcons.Folder,
        title = "Projects and files",
        paragraphs = listOf(
            "The Home screen lists every project stored on this device. Use the search field, filter chips and sort menu to find one quickly.",
            "Tap New project to choose a name, aspect ratio, resolution, frame rate and background colour.",
            "Open the menu on a project card to pin, rename, share or delete it. Import shares a project file from another device via the folder button in the header."
        )
    ),
    HelpTopic(
        icon = ChromeIcons.ShapeTab,
        title = "Canvas and gestures",
        paragraphs = listOf(
            "Tap a layer on the canvas to select it; tap empty space to deselect. Press and hold a layer in the timeline to toggle multi-selection.",
            "Drag the selected layer on the canvas to move it, pinch with two fingers to resize it, and twist to rotate it. Double-tap a text layer to edit its copy.",
            "Use the Move & transform tool for precise position, size, rotation, skew and pivot values. Use the safe-frame button in the toolbar to preview title-safe guides."
        )
    ),
    HelpTopic(
        icon = ChromeIcons.ObjectTab,
        title = "Layers",
        paragraphs = listOf(
            "Add shapes, text, images, video, audio, camera layers, groups and vector drawings from the plus button.",
            "The Layers panel lets you reorder, duplicate, rename, lock, hide, group or delete layers and save a layer as an element.",
            "Copy and paste a layer, or copy only its style or its whole effect stack, to reuse a look across the project."
        )
    ),
    HelpTopic(
        icon = ChromeIcons.PreviewMode,
        title = "Timeline",
        paragraphs = listOf(
            "Every layer has a clip on the timeline. Drag a clip to change when it starts, or drag either edge to trim it.",
            "Select a clip and use the timing actions to trim to the playhead, split at the playhead, align or cascade several selected layers.",
            "Audio and video clips have a speed control and audio clips can be muted. Markers can be toggled at the playhead for quick navigation."
        )
    ),
    HelpTopic(
        icon = PanelIcons.Easing,
        title = "Keyframes and curves",
        paragraphs = listOf(
            "Tap the diamond next to an animatable property to add or remove a keyframe at the playhead. Animated properties show every keyframe on their timeline row.",
            "Drag keyframes to retime them. Use the curve editor to change easing, apply presets, or copy, paste and mirror keyframe sets between properties.",
            "Use the previous and next keyframe buttons beside the transport controls to jump between animation points."
        )
    ),
    HelpTopic(
        icon = HomeIcons.ToolsTab,
        title = "Effects",
        paragraphs = listOf(
            "Open the Effects panel to browse categories, search the library, mark favourites and add an effect to the selected layer.",
            "Each applied effect appears as a row on the layer. Reorder or toggle effects, copy one effect or the whole stack, and tap an effect to edit its parameters.",
            "Effect parameters can be animated with keyframes like any other property."
        )
    ),
    HelpTopic(
        icon = HomeIcons.Export,
        title = "Export",
        paragraphs = listOf(
            "Tap Export in the editor toolbar to render an MP4. Choose quality, frame range and whether audio is included.",
            "The export sheet shows the output size, estimated file size and estimated time before you start.",
            "Keep the app open while exporting. When the render finishes the MP4 is saved and ready to share."
        )
    )
)

@Composable
fun HelpScreen(onBack: () -> Unit) {
    var expanded by remember { mutableStateOf(setOf(0)) }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        StudioTopBar(title = "Help and gestures", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp)
        ) {
            Text(
                text = "Short guides for each part of the editor. Tap a topic to expand it.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(12.dp))
            helpTopics.forEachIndexed { index, topic ->
                val open = index in expanded
                StudioCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .studioClickable {
                                expanded = if (open) expanded - index else expanded + index
                            }
                            .padding(horizontal = 14.dp, vertical = 13.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(9.dp))
                                .background(StudioPalette.InputBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(topic.icon, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = topic.title,
                            style = AppText.SectionTitle,
                            color = StudioPalette.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = if (open) ChromeIcons.ChevronDown else ChromeIcons.ChevronRight,
                            contentDescription = if (open) "Collapse" else "Expand",
                            tint = StudioPalette.TextMuted,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (open) {
                        StudioDivider(modifier = Modifier.padding(horizontal = 14.dp))
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                        ) {
                            topic.paragraphs.forEachIndexed { pIndex, paragraph ->
                                if (pIndex > 0) Spacer(Modifier.height(8.dp))
                                Text(text = paragraph, style = AppText.Body, color = StudioPalette.TextSecondary)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

private data class ReleaseNote(val title: String, val detail: String)

private val releaseNotes = listOf(
    ReleaseNote(
        "Studio design system",
        "The interface now uses one dark palette, a single Inter type scale and monospace timecodes, with hand-drawn icons throughout."
    ),
    ReleaseNote(
        "New onboarding and home",
        "A three-step first-run guide introduces the editor. The Home screen adds search, filters, sorting and project card menus."
    ),
    ReleaseNote(
        "Effects library",
        "Browse the full built-in effect catalogue by category, save favourites and adjust every parameter from one panel."
    ),
    ReleaseNote(
        "MP4 export",
        "Choose quality, output range and audio inclusion before rendering a video directly from the editor."
    )
)

@Composable
fun WhatsNewScreen(onBack: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        StudioTopBar(title = "What's new", onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            StudioBadge(text = "Version ${BuildConfig.VERSION_NAME}", color = StudioPalette.Accent)
            Spacer(Modifier.height(12.dp))
            Text(text = "Highlights in this version", style = AppText.ScreenTitle, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(14.dp))
            releaseNotes.forEach { note ->
                StudioCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    contentPadding = PaddingValues(14.dp)
                ) {
                    Text(text = note.title, style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(5.dp))
                    Text(text = note.detail, style = AppText.Body, color = StudioPalette.TextSecondary)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}


private data class TutorialStep(
    val title: String,
    val body: String,
    val hint: String? = null
)

private val tutorialSteps = listOf(
    TutorialStep(
        "Welcome!",
        "In about 5 minutes you will make a short animation and learn the basics. Use a practice project for this tour so your own projects stay untouched."
    ),
    TutorialStep(
        "Your editor",
        "Preview on top, play bar below it, timeline at the bottom. Every layer gets its own timeline row."
    ),
    TutorialStep(
        "Add a picture",
        "Tap +, open the Media tab and tap a photo. No photo handy? Pick any image from this device.",
        "Open Add layer, choose Media and pick an image."
    ),
    TutorialStep(
        "Move it with your fingers",
        "Drag the picture on the canvas to move it. Use the Move & transform tool for exact position, size, rotation, skew and pivot values.",
        "Select the picture on the canvas or in the timeline, then drag it."
    ),
    TutorialStep(
        "Play and scrub",
        "Swipe the timeline to move through time, or tap play. The middle line is the playhead.",
        "Use Undo and Redo in the play bar any time you want to step back."
    ),
    TutorialStep(
        "Cut and trim",
        "Swipe the ruler to put the playhead on the clip, then tap Split to cut it. Drag either clip edge to trim it.",
        "Select the clip, then tap Split in the timeline actions."
    ),
    TutorialStep(
        "Add text",
        "Tap +, then Text. Type a short word and confirm to add it to the canvas.",
        "Double-tap a text layer on the canvas to edit its copy."
    ),
    TutorialStep(
        "Animate with keyframes",
        "Open Move & transform and tap the diamond next to a property to add a keyframe. Swipe the ruler to move the playhead, change the value, and a second keyframe is created.",
        "Animated properties show every keyframe on their timeline row."
    ),
    TutorialStep(
        "Smooth the motion",
        "Swipe the ruler to put the playhead between your two keyframes, then open the curve editor to adjust easing or apply a preset.",
        "Use the easing button beside an animated property."
    ),
    TutorialStep(
        "Add an effect",
        "Open Effects, tap Add effect and pick one. Then drag one of its sliders to tune it.",
        "You can reorder, toggle, copy and paste effects from the layer's Effects panel."
    ),
    TutorialStep(
        "Ready-made animations",
        "Use the built-in animation presets to add an In, Out or Loop animation to the selected layer.",
        "Presets create editable keyframes for you."
    ),
    TutorialStep(
        "Add sound",
        "Tap +, open the Audio tab and pick a sound or music file from this device.",
        "Audio clips can be muted and their speed adjusted in the timeline."
    ),
    TutorialStep(
        "Layers and undo",
        "Undo and Redo are the first two buttons in the play bar. Open the Layers panel to reorder, rename, duplicate, lock or hide layers.",
        "Try Undo, then Redo."
    ),
    TutorialStep(
        "Your work is safe",
        "Your project saves by itself. The gear button opens project settings, and on the Home screen you can pin, rename, share or delete projects.",
        "Project files can be shared from the Home screen menu."
    ),
    TutorialStep(
        "Export",
        "Tap Export to open the export sheet, where you choose quality, range and audio. You do not have to export now."
    ),
    TutorialStep(
        "You did it!",
        "You know the basics now. Help and this tutorial are in Settings on the Home screen. Have fun creating!"
    )
)

@Composable
fun TutorialScreen(onBack: () -> Unit) {
    var stepIndex by remember { mutableStateOf(0) }
    val step = tutorialSteps[stepIndex]
    val isFirst = stepIndex == 0
    val isLast = stepIndex == tutorialSteps.lastIndex

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        StudioTopBar(
            title = "Tutorial",
            subtitle = "Step ${stepIndex + 1} of ${tutorialSteps.size}",
            onBack = onBack
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            StudioProgressBar(progress = (stepIndex + 1).toFloat() / tutorialSteps.size.toFloat())
            Spacer(Modifier.height(18.dp))
            StudioCard(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(30.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(StudioPalette.AccentSubtleBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "${stepIndex + 1}",
                            style = AppText.Timecode,
                            color = StudioPalette.Accent
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = step.title,
                        style = AppText.ScreenTitle,
                        color = StudioPalette.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(text = step.body, style = AppText.Body, color = StudioPalette.TextSecondary)
                if (step.hint != null) {
                    Spacer(Modifier.height(12.dp))
                    StudioDivider()
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(
                            imageVector = PanelIcons.Easing,
                            contentDescription = null,
                            tint = StudioPalette.Accent,
                            modifier = Modifier.size(16.dp).padding(top = 0.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = step.hint,
                            style = AppText.Secondary,
                            color = StudioPalette.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                tutorialSteps.indices.forEach { index ->
                    val active = index == stepIndex
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(width = if (active) 18.dp else 6.dp, height = 6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(if (active) StudioPalette.Accent else StudioPalette.Border)
                            .studioClickable { stepIndex = index }
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!isFirst) {
                    StudioButton(
                        text = "Back",
                        onClick = { stepIndex -= 1 },
                        style = StudioButtonStyle.Secondary
                    )
                }
                Spacer(Modifier.weight(1f))
                StudioButton(
                    text = if (isLast) "Finish" else "Next",
                    onClick = {
                        if (isLast) onBack() else stepIndex += 1
                    },
                    style = StudioButtonStyle.Primary
                )
            }
        }
    }
}
