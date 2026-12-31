package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioButtonStyle
import com.example.ui.icons.HomeIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette

/**
 * Editor destination shown when no project is open (fresh install or after deleting the active
 * project). The shell keeps the bottom navigation visible with Projects active.
 */
@Composable
fun EditorEmptyScreen(
    onNewProject: () -> Unit,
    onOpenProjects: () -> Unit,
    onImportProjectUri: (Uri) -> Unit
) {
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportProjectUri(uri)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .testTag("editor_empty_screen")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppMark(size = 28.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(text = "AI MOTION", style = AppText.Metadata, color = StudioPalette.Accent)
                Text(text = "Editor", style = AppText.ScreenTitle, color = StudioPalette.TextPrimary)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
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
                Icon(
                    imageVector = HomeIcons.Folder,
                    contentDescription = null,
                    tint = StudioPalette.Accent,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "No project open",
                style = AppText.ScreenTitle,
                color = StudioPalette.TextPrimary,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Create a new project or open an existing one to start editing. Your most recent project opens here automatically next time.",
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
                modifier = Modifier.heightIn(min = 50.dp).testTag("editor_empty_new_project")
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Open projects",
                onClick = onOpenProjects,
                icon = HomeIcons.Folder,
                style = StudioButtonStyle.Secondary,
                fillWidth = true,
                modifier = Modifier.heightIn(min = 50.dp).testTag("editor_empty_open_projects")
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Import project file",
                onClick = { importLauncher.launch(arrayOf("*/*")) },
                icon = HomeIcons.ImportFile,
                style = StudioButtonStyle.Ghost,
                fillWidth = true,
                modifier = Modifier.heightIn(min = 48.dp)
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}
