package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ProjectSummary
import com.example.model.ShapeType
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioBottomSheet
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioButtonStyle
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioChip
import com.example.ui.components.StudioIconButton
import com.example.ui.components.StudioSectionTitle
import com.example.ui.components.StudioTextField
import com.example.ui.components.studioClickable
import com.example.ui.icons.AppNavIcons
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.HomeIcons
import com.example.ui.icons.TextIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette
import kotlin.math.roundToInt

private data class QuickStartTemplate(
    val title: String,
    val subtitle: String,
    val icon: ImageVector
)

private val quickStartTemplates = listOf(
    QuickStartTemplate("Kinetic Title", "Bold animated title card", TextIcons.Edit),
    QuickStartTemplate("Social Reel", "9:16 short-form starter", HomeIcons.Aspect),
    QuickStartTemplate("Promo Story", "Multi-scene promo layout", HomeIcons.TemplatesTabOn)
)

/**
 * Home tab (single-shell). Uses real [ProjectSummary] data only: continue editing, recent
 * projects and UI-only quick-start template cards. Empty, loading and error states are honest.
 */
@Composable
fun HomeScreen(
    projects: List<ProjectSummary>,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onOpenProject: (String) -> Unit,
    onRequestCreateProject: () -> Unit,
    onSeeAllProjects: () -> Unit,
    onImportUri: (android.net.Uri) -> Unit,
    onPinProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onShareProject: (String) -> Unit,
    onTemplateClick: (String) -> Unit
) {
    var menuProjectId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var detailsTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onImportUri(uri)
    }
    val pickMedia: () -> Unit = {
        mediaPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo))
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .testTag("home_screen")
    ) {
        // Compact wordmark + Home label
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppMark(size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "AI MOTION",
                    style = AppText.Metadata,
                    color = StudioPalette.Accent
                )
                Text(
                    text = "Home",
                    style = AppText.ScreenTitle,
                    color = StudioPalette.TextPrimary
                )
            }
        }

        when {
            isLoading -> HomeLoadingContent()
            errorMessage != null -> HomeErrorContent(message = errorMessage, onRetry = onRetry)
            projects.isEmpty() -> HomeEmptyContent(
                onNewProject = onRequestCreateProject,
                onImportMedia = pickMedia
            )
            else -> HomePopulatedContent(
                projects = projects,
                onOpenProject = onOpenProject,
                onNewProject = onRequestCreateProject,
                onImportMedia = pickMedia,
                onSeeAllProjects = onSeeAllProjects,
                onTemplateClick = onTemplateClick,
                menuProjectId = menuProjectId,
                onMenuProject = { menuProjectId = it },
                onPin = { onPinProject(it.id) },
                onRename = { renameTarget = it },
                onDuplicate = { onDuplicateProject(it.id) },
                onDetails = { detailsTarget = it },
                onShare = { onShareProject(it.id) },
                onDelete = { deleteTarget = it }
            )
        }
    }

    renameTarget?.let { target ->
        ProjectRenameDialog(
            project = target,
            onDismiss = { renameTarget = null },
            onRename = { onRenameProject(target.id, it) }
        )
    }
    deleteTarget?.let { target ->
        ProjectDeleteDialog(
            project = target,
            onDismiss = { deleteTarget = null },
            onDelete = { onDeleteProject(target.id) }
        )
    }
    detailsTarget?.let { target ->
        ProjectDetailsDialog(
            project = target,
            onDismiss = { detailsTarget = null }
        )
    }
}

@Composable
private fun HomeLoadingContent() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("home_loading")
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioPalette.CardPanel)
            )
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioPalette.CardPanel)
            )
        }
        Spacer(Modifier.height(16.dp))
        Text(text = "Loading projects…", style = AppText.Label, color = StudioPalette.TextMuted)
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(168.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(StudioPalette.CardPanel)
                .border(1.dp, StudioPalette.Border, RoundedCornerShape(12.dp))
        )
        Spacer(Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            repeat(2) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(128.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(StudioPalette.CardPanel)
                        .border(1.dp, StudioPalette.Border, RoundedCornerShape(12.dp))
                )
            }
        }
    }
}

@Composable
private fun HomeErrorContent(message: String, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp)
            .padding(top = 48.dp)
            .testTag("home_error"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(StudioPalette.CardPanel)
                .border(1.dp, StudioPalette.Border, RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(ChromeIcons.Gear, contentDescription = null, tint = StudioPalette.Warning, modifier = Modifier.size(24.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Couldn't load projects",
            style = AppText.SectionTitle,
            color = StudioPalette.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = message,
            style = AppText.Body,
            color = StudioPalette.TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        StudioButton(
            text = "Retry",
            onClick = onRetry,
            icon = TextIcons.Recent,
            style = StudioButtonStyle.Secondary
        )
    }
}

@Composable
private fun HomeEmptyContent(
    onNewProject: () -> Unit,
    onImportMedia: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .testTag("home_empty"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(36.dp))
        Box(
            modifier = Modifier
                .size(64.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(StudioPalette.CardPanel)
                .border(1.dp, StudioPalette.Border, RoundedCornerShape(18.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(HomeIcons.Folder, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(28.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(
            text = "Your studio starts here.",
            style = AppText.ScreenTitle,
            color = StudioPalette.TextPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "Create a blank project or import media to begin. Projects open straight into the Editor.",
            style = AppText.Body,
            color = StudioPalette.TextSecondary,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(22.dp))
        StudioButton(
            text = "New project",
            onClick = onNewProject,
            icon = HomeIcons.Plus,
            fillWidth = true,
            modifier = Modifier.heightIn(min = 50.dp).testTag("home_empty_new_project")
        )
        Spacer(Modifier.height(10.dp))
        StudioButton(
            text = "Import media",
            onClick = onImportMedia,
            icon = HomeIcons.Upload,
            style = StudioButtonStyle.Secondary,
            fillWidth = true,
            modifier = Modifier.heightIn(min = 50.dp).testTag("home_empty_import_media")
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun HomePopulatedContent(
    projects: List<ProjectSummary>,
    onOpenProject: (String) -> Unit,
    onNewProject: () -> Unit,
    onImportMedia: () -> Unit,
    onSeeAllProjects: () -> Unit,
    onTemplateClick: (String) -> Unit,
    menuProjectId: String?,
    onMenuProject: (String?) -> Unit,
    onPin: (ProjectSummary) -> Unit,
    onRename: (ProjectSummary) -> Unit,
    onDuplicate: (ProjectSummary) -> Unit,
    onDetails: (ProjectSummary) -> Unit,
    onShare: (ProjectSummary) -> Unit,
    onDelete: (ProjectSummary) -> Unit
) {
    val sorted = remember(projects) { projects.sortedByDescending { it.lastOpenedAtMs } }
    val hero = sorted.firstOrNull()
    val recent = sorted.filter { it.id != hero?.id }.take(4)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(bottom = 24.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StudioButton(
                text = "New project",
                onClick = onNewProject,
                icon = HomeIcons.Plus,
                fillWidth = true,
                modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("home_new_project")
            )
            StudioButton(
                text = "Import media",
                onClick = onImportMedia,
                icon = HomeIcons.Upload,
                style = StudioButtonStyle.Secondary,
                fillWidth = true,
                modifier = Modifier.weight(1f).heightIn(min = 50.dp).testTag("home_import_media")
            )
        }

        Spacer(Modifier.height(20.dp))
        if (hero != null) {
            StudioSectionTitle(
                title = "Continue editing",
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(8.dp))
            ContinueEditingCard(
                project = hero,
                menuOpen = menuProjectId == hero.id,
                onOpen = { onOpenProject(hero.id) },
                onMenuOpen = { onMenuProject(hero.id) },
                onDismissMenu = { onMenuProject(null) },
                onPin = { onPin(hero) },
                onRename = { onRename(hero) },
                onDuplicate = { onDuplicate(hero) },
                onDetails = { onDetails(hero) },
                onShare = { onShare(hero) },
                onDelete = { onDelete(hero) }
            )
        }

        Spacer(Modifier.height(20.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Recent projects",
                style = AppText.SectionTitle,
                color = StudioPalette.TextPrimary,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "See all",
                style = AppText.Label,
                color = StudioPalette.Accent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .studioClickable(onClick = onSeeAllProjects)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("home_see_all_projects")
            )
        }
        Spacer(Modifier.height(8.dp))
        if (recent.isEmpty()) {
            Text(
                text = "New projects you create will appear here for quick access.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                recent.forEach { project ->
                    RecentProjectCard(
                        project = project,
                        menuOpen = menuProjectId == project.id,
                        onOpen = { onOpenProject(project.id) },
                        onMenuOpen = { onMenuProject(project.id) },
                        onDismissMenu = { onMenuProject(null) },
                        onPin = { onPin(project) },
                        onRename = { onRename(project) },
                        onDuplicate = { onDuplicate(project) },
                        onDetails = { onDetails(project) },
                        onShare = { onShare(project) },
                        onDelete = { onDelete(project) }
                    )
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        StudioSectionTitle(
            title = "Quick start",
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = "Template cards are UI previews only in this build.",
            style = AppText.Secondary,
            color = StudioPalette.TextMuted,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            quickStartTemplates.forEach { template ->
                QuickStartCard(
                    template = template,
                    onClick = { onTemplateClick(template.title) }
                )
            }
        }
    }
}

@Composable
private fun ContinueEditingCard(
    project: ProjectSummary,
    menuOpen: Boolean,
    onOpen: () -> Unit,
    onMenuOpen: () -> Unit,
    onDismissMenu: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDetails: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    StudioCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .testTag("home_continue_editing_card"),
        onClick = onOpen,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ProjectPreviewBox(
                project = project,
                modifier = Modifier.size(92.dp),
                corner = 10.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = AppText.SectionTitle,
                    color = StudioPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${project.width} × ${project.height} · ${project.fps} fps",
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${project.layerCount} layer${if (project.layerCount == 1) "" else "s"} · ${formatDurationShort(project.durationMs)}",
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary,
                    maxLines = 1
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Last opened ${formatProjectLastOpened(project.lastOpenedAtMs)}",
                    style = AppText.Metadata,
                    color = StudioPalette.TextMuted,
                    maxLines = 1
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StudioButton(
                text = "Continue editing",
                onClick = onOpen,
                icon = ChromeIcons.Play,
                fillWidth = true,
                modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("home_continue_editing_button")
            )
            Spacer(Modifier.width(8.dp))
            Box {
                StudioIconButton(
                    icon = ChromeIcons.More,
                    contentDescription = "Project options",
                    onClick = onMenuOpen,
                    bordered = true,
                    background = StudioPalette.InputBg,
                    size = 44.dp,
                    iconSize = 18.dp
                )
                ProjectOverflowMenu(
                    project = project,
                    expanded = menuOpen,
                    onDismiss = onDismissMenu,
                    onOpen = onOpen,
                    onPin = onPin,
                    onRename = onRename,
                    onDuplicate = onDuplicate,
                    onDetails = onDetails,
                    onShare = onShare,
                    onDelete = onDelete
                )
            }
        }
    }
}

@Composable
private fun RecentProjectCard(
    project: ProjectSummary,
    menuOpen: Boolean,
    onOpen: () -> Unit,
    onMenuOpen: () -> Unit,
    onDismissMenu: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDetails: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    StudioCard(
        modifier = Modifier.width(182.dp),
        onClick = onOpen,
        contentPadding = PaddingValues(10.dp)
    ) {
        ProjectPreviewBox(
            project = project,
            modifier = Modifier.fillMaxWidth().height(92.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = project.name,
                    style = AppText.BodyMedium,
                    color = StudioPalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${project.width} × ${project.height}",
                    style = AppText.Secondary,
                    color = StudioPalette.TextMuted,
                    maxLines = 1
                )
            }
            Box {
                StudioIconButton(
                    icon = ChromeIcons.More,
                    contentDescription = "Project options",
                    onClick = onMenuOpen,
                    size = 30.dp,
                    iconSize = 16.dp
                )
                ProjectOverflowMenu(
                    project = project,
                    expanded = menuOpen,
                    onDismiss = onDismissMenu,
                    onOpen = onOpen,
                    onPin = onPin,
                    onRename = onRename,
                    onDuplicate = onDuplicate,
                    onDetails = onDetails,
                    onShare = onShare,
                    onDelete = onDelete
                )
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${project.layerCount} layer${if (project.layerCount == 1) "" else "s"} · ${formatDurationShort(project.durationMs)}",
            style = AppText.Label,
            color = StudioPalette.TextSecondary,
            maxLines = 1
        )
        Text(
            text = formatProjectLastOpened(project.lastOpenedAtMs),
            style = AppText.Metadata,
            color = StudioPalette.TextMuted,
            maxLines = 1
        )
    }
}

@Composable
private fun QuickStartCard(
    template: QuickStartTemplate,
    onClick: () -> Unit
) {
    StudioCard(
        modifier = Modifier.width(168.dp),
        onClick = onClick,
        contentPadding = PaddingValues(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(StudioPalette.AccentSubtleBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(template.icon, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = template.title,
            style = AppText.BodyMedium,
            color = StudioPalette.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = template.subtitle,
            style = AppText.Secondary,
            color = StudioPalette.TextSecondary,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(8.dp))
        StudioBadge(text = "Template", color = StudioPalette.TextSecondary)
    }
}

private data class RatioOption(val label: String, val w: Int, val h: Int)

private val ratioOptions = listOf(
    RatioOption("9:16", 9, 16),
    RatioOption("16:9", 16, 9),
    RatioOption("1:1", 1, 1),
    RatioOption("4:5", 4, 5),
    RatioOption("4:3", 4, 3),
    RatioOption("Custom", 0, 0)
)

private data class ResolutionOption(val label: String, val shortSide: Int)

private val resolutionOptions = listOf(
    ResolutionOption("720p", 720),
    ResolutionOption("1080p", 1080),
    ResolutionOption("4K", 2160)
)

private val backgroundSwatches = listOf(
    0xFF17191D, 0xFF000000, 0xFF22252B, 0xFF303B49,
    0xFF91A9C9, 0xFF7FA995, 0xFFD0AE78, 0xFFC98282, 0xFFF3F4F6
)

@Composable
fun CreateProjectSheet(
    defaultName: String,
    onDismiss: () -> Unit,
    onCreate: (name: String, width: Int, height: Int, fps: Int, bgArgb: Long) -> Unit
) {
    var name by remember { mutableStateOf(defaultName) }
    var ratioLabel by remember { mutableStateOf("9:16") }
    var resolutionLabel by remember { mutableStateOf("1080p") }
    var fps by remember { mutableStateOf(30) }
    var customWText by remember { mutableStateOf("1080") }
    var customHText by remember { mutableStateOf("1920") }
    var bgArgb by remember { mutableStateOf(0xFF17191D) }

    val selectedRatio = ratioOptions.firstOrNull { it.label == ratioLabel } ?: ratioOptions.first()
    val isCustom = selectedRatio.w == 0
    val customW = customWText.toIntOrNull()
    val customH = customHText.toIntOrNull()
    val validCustom = isCustom && customW != null && customH != null &&
        customW in 64..4096 && customH in 64..4096

    val shortSide = resolutionOptions.firstOrNull { it.label == resolutionLabel }?.shortSide ?: 1080
    val (outW, outH) = when {
        isCustom && validCustom -> evenDimension(customW!!) to evenDimension(customH!!)
        isCustom -> 0 to 0
        else -> dimensionsFor(selectedRatio.w, selectedRatio.h, shortSide)
    }
    val canCreate = name.isNotBlank() && outW > 0 && outH > 0

    StudioBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 20.dp)
        ) {
            Text(text = "New project", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(14.dp))

            StudioTextField(
                value = name,
                onValueChange = { name = it },
                label = "Name",
                placeholder = "Project name"
            )

            Spacer(Modifier.height(16.dp))
            Text(text = "Aspect ratio", style = AppText.Label, color = StudioPalette.TextSecondary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ratioOptions.forEach { option ->
                    StudioChip(
                        text = option.label,
                        selected = ratioLabel == option.label,
                        onClick = { ratioLabel = option.label },
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }

            if (isCustom) {
                Spacer(Modifier.height(12.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    StudioTextField(
                        value = customWText,
                        onValueChange = { v -> customWText = v.filter { it.isDigit() }.take(4) },
                        label = "Width (px)",
                        placeholder = "1080",
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(10.dp))
                    StudioTextField(
                        value = customHText,
                        onValueChange = { v -> customHText = v.filter { it.isDigit() }.take(4) },
                        label = "Height (px)",
                        placeholder = "1920",
                        modifier = Modifier.weight(1f)
                    )
                }
                if (customW != null && customH != null && !validCustom) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Width and height must be between 64 and 4096 px.",
                        style = AppText.Secondary,
                        color = StudioPalette.Error
                    )
                }
            } else {
                Spacer(Modifier.height(16.dp))
                Text(text = "Resolution", style = AppText.Label, color = StudioPalette.TextSecondary)
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    resolutionOptions.forEach { option ->
                        StudioChip(
                            text = option.label,
                            selected = resolutionLabel == option.label,
                            onClick = { resolutionLabel = option.label },
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(text = "Frame rate", style = AppText.Label, color = StudioPalette.TextSecondary)
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                listOf(24, 30, 60).forEach { option ->
                    StudioChip(
                        text = "$option fps",
                        selected = fps == option,
                        onClick = { fps = option },
                        modifier = Modifier.padding(end = 8.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(text = "Background", style = AppText.Label, color = StudioPalette.TextSecondary)
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically
            ) {
                backgroundSwatches.forEach { argb ->
                    val selected = bgArgb == argb
                    Box(
                        modifier = Modifier
                            .padding(end = 10.dp)
                            .size(34.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(argb.toInt()))
                            .border(
                                width = if (selected) 2.dp else 1.dp,
                                color = if (selected) StudioPalette.SelectedBorder else StudioPalette.Border,
                                shape = RoundedCornerShape(10.dp)
                            )
                            .clickable { bgArgb = argb },
                        contentAlignment = Alignment.Center
                    ) {
                        if (selected) {
                            Icon(
                                imageVector = TextIcons.Tick,
                                contentDescription = null,
                                tint = if (argb == 0xFFF3F4F6) StudioPalette.MainBg else StudioPalette.TextPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioPalette.CardPanel)
                    .border(1.dp, StudioPalette.Border, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(HomeIcons.Resolution, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (outW > 0) "$outW × $outH px · $fps fps" else "Enter a custom size",
                    style = AppText.Timecode,
                    color = StudioPalette.TextPrimary
                )
            }

            Spacer(Modifier.height(16.dp))
            StudioButton(
                text = "Create project",
                onClick = {
                    if (canCreate) onCreate(name.trim(), outW, outH, fps, bgArgb)
                },
                enabled = canCreate,
                icon = HomeIcons.Plus,
                fillWidth = true
            )
        }
    }
}

private fun evenDimension(value: Int): Int = (value / 2) * 2

private fun dimensionsFor(ratioW: Int, ratioH: Int, shortSide: Int): Pair<Int, Int> {
    val w: Int
    val h: Int
    if (ratioW <= ratioH) {
        w = shortSide
        h = (shortSide.toFloat() * ratioH / ratioW).roundToInt()
    } else {
        h = shortSide
        w = (shortSide.toFloat() * ratioW / ratioH).roundToInt()
    }
    return evenDimension(w) to evenDimension(h)
}
