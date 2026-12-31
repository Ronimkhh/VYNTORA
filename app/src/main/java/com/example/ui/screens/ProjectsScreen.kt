package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ProjectSummary
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioChip
import com.example.ui.components.StudioEmptyState
import com.example.ui.components.StudioIconButton
import com.example.ui.components.StudioMenuItem
import com.example.ui.components.StudioDropdownMenu
import com.example.ui.components.StudioTextField
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.HomeIcons
import com.example.ui.icons.TextIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette

private enum class ProjectFilter(val label: String) { ALL("All"), PINNED("Pinned"), RECENT("Recent") }

private enum class ProjectSort(val label: String) {
    RECENT("Recent first"),
    NAME("Name A–Z"),
    LAYERS("Most layers")
}

@Composable
fun ProjectsScreen(
    projects: List<ProjectSummary>,
    isLoading: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onOpenProject: (String) -> Unit,
    onRequestCreateProject: () -> Unit,
    onImportProjectUri: (android.net.Uri) -> Unit,
    onPinProject: (String) -> Unit,
    onRenameProject: (String, String) -> Unit,
    onDuplicateProject: (String) -> Unit,
    onDeleteProject: (String) -> Unit,
    onShareProject: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(ProjectFilter.ALL) }
    var sort by remember { mutableStateOf(ProjectSort.RECENT) }
    var sortMenuOpen by remember { mutableStateOf(false) }
    var menuProjectId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var deleteTarget by remember { mutableStateOf<ProjectSummary?>(null) }
    var detailsTarget by remember { mutableStateOf<ProjectSummary?>(null) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportProjectUri(uri)
    }

    val visibleProjects = remember(projects, query, filter, sort) {
        val now = System.currentTimeMillis()
        val filtered = projects.filter { p ->
            val matchesQuery = query.isBlank() || p.name.contains(query.trim(), ignoreCase = true)
            val matchesFilter = when (filter) {
                ProjectFilter.ALL -> true
                ProjectFilter.PINNED -> p.pinned
                ProjectFilter.RECENT -> now - p.lastOpenedAtMs <= 7L * 24L * 60L * 60L * 1000L
            }
            matchesQuery && matchesFilter
        }
        when (sort) {
            ProjectSort.RECENT -> filtered.sortedWith(compareByDescending<ProjectSummary> { it.pinned }.thenByDescending { it.lastOpenedAtMs })
            ProjectSort.NAME -> filtered.sortedBy { it.name.lowercase() }
            ProjectSort.LAYERS -> filtered.sortedByDescending { it.layerCount }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .imePadding()
            .testTag("projects_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(text = "Projects", style = AppText.ScreenTitle, color = StudioPalette.TextPrimary)
                Text(
                    text = when {
                        isLoading -> "Loading…"
                        projects.isEmpty() -> "No projects yet"
                        else -> "${projects.size} project${if (projects.size == 1) "" else "s"} on this device"
                    },
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            StudioIconButton(
                icon = HomeIcons.ImportFile,
                contentDescription = "Import project file",
                onClick = { importLauncher.launch(arrayOf("*/*")) },
                bordered = true,
                background = StudioPalette.InputBg,
                size = 44.dp
            )
            Spacer(Modifier.width(6.dp))
            StudioButton(
                text = "New",
                onClick = onRequestCreateProject,
                icon = HomeIcons.Plus,
                modifier = Modifier.testTag("projects_new_project")
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StudioTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = "Search projects",
                leadingIcon = TextIcons.Search,
                modifier = Modifier.weight(1f),
                trailing = {
                    if (query.isNotEmpty()) {
                        StudioIconButton(
                            icon = ChromeIcons.Close,
                            contentDescription = "Clear search",
                            onClick = { query = "" },
                            size = 26.dp,
                            iconSize = 14.dp
                        )
                    }
                }
            )
            Spacer(Modifier.width(8.dp))
            Box {
                StudioIconButton(
                    icon = TextIcons.Menu,
                    contentDescription = "Sort projects",
                    onClick = { sortMenuOpen = true },
                    bordered = true,
                    background = StudioPalette.InputBg,
                    size = 44.dp
                )
                StudioDropdownMenu(
                    expanded = sortMenuOpen,
                    onDismissRequest = { sortMenuOpen = false },
                    items = ProjectSort.entries.map { option ->
                        StudioMenuItem(
                            label = option.label,
                            icon = if (option == sort) TextIcons.Tick else null,
                            tint = if (option == sort) StudioPalette.Accent else StudioPalette.TextPrimary,
                            onClick = { sort = option }
                        )
                    }
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ProjectFilter.entries.forEach { option ->
                StudioChip(
                    text = option.label,
                    selected = filter == option,
                    onClick = { filter = option },
                    modifier = Modifier.padding(end = 8.dp)
                )
            }
        }

        Spacer(Modifier.height(10.dp))

        when {
            isLoading -> {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth().padding(16.dp),
                    contentAlignment = Alignment.TopCenter
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(96.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(StudioPalette.CardPanel)
                                    .border(1.dp, StudioPalette.Border, RoundedCornerShape(12.dp))
                            )
                        }
                    }
                }
            }
            errorMessage != null -> {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    StudioEmptyState(
                        icon = ChromeIcons.Gear,
                        title = "Couldn't load projects",
                        message = errorMessage,
                        actionText = "Retry",
                        onAction = onRetry
                    )
                }
            }
            visibleProjects.isEmpty() -> {
                Box(
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (projects.isEmpty()) {
                        StudioEmptyState(
                            icon = HomeIcons.Folder,
                            title = "Your studio starts here.",
                            message = "Create a blank canvas, or import a project file shared from another device.",
                            actionText = "New project",
                            onAction = onRequestCreateProject
                        )
                    } else {
                        StudioEmptyState(
                            icon = TextIcons.Search,
                            title = "Nothing matches",
                            message = "Try a different search term or filter.",
                            actionText = "Clear filters",
                            onAction = {
                                query = ""
                                filter = ProjectFilter.ALL
                            }
                        )
                    }
                }
            }
            else -> {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 156.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(visibleProjects, key = { it.id }) { project ->
                        ProjectGridCard(
                            project = project,
                            menuOpen = menuProjectId == project.id,
                            onOpen = { onOpenProject(project.id) },
                            onDismissMenu = { if (menuProjectId == project.id) menuProjectId = null },
                            onOpenMenu = { menuProjectId = project.id },
                            onPin = { onPinProject(project.id) },
                            onRename = { renameTarget = project },
                            onDuplicate = { onDuplicateProject(project.id) },
                            onDetails = { detailsTarget = project },
                            onShare = { onShareProject(project.id) },
                            onDelete = { deleteTarget = project }
                        )
                    }
                }
            }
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
private fun ProjectGridCard(
    project: ProjectSummary,
    menuOpen: Boolean,
    onOpen: () -> Unit,
    onDismissMenu: () -> Unit,
    onOpenMenu: () -> Unit,
    onPin: () -> Unit,
    onRename: () -> Unit,
    onDuplicate: () -> Unit,
    onDetails: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    com.example.ui.components.StudioCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onOpen,
        contentPadding = PaddingValues(10.dp)
    ) {
        ProjectPreviewBox(
            project = project,
            modifier = Modifier.fillMaxWidth().height(88.dp)
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = project.name,
                style = AppText.BodyMedium,
                color = StudioPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Box {
                StudioIconButton(
                    icon = ChromeIcons.More,
                    contentDescription = "Project options",
                    onClick = onOpenMenu,
                    size = 28.dp,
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
        Text(
            text = "${project.width} × ${project.height} · ${project.fps} fps",
            style = AppText.Secondary,
            color = StudioPalette.TextSecondary,
            maxLines = 1
        )
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = formatDurationShort(project.durationMs),
                style = AppText.Timecode,
                color = StudioPalette.Accent
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "${project.layerCount} layer${if (project.layerCount == 1) "" else "s"}",
                style = AppText.Label,
                color = StudioPalette.TextMuted,
                maxLines = 1
            )
        }
    }
}
