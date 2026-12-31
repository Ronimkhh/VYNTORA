package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioButtonStyle
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioDivider
import com.example.ui.icons.HomeIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette

/**
 * Assets tab. Media and saved elements currently live inside each project (there is no separate
 * global asset index in this build), so this screen explains that honestly instead of listing
 * placeholder assets.
 */
@Composable
fun AssetsScreen(
    projectCount: Int,
    onOpenEditor: () -> Unit,
    onOpenProjects: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .testTag("assets_screen")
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
                Text(text = "Assets", style = AppText.ScreenTitle, color = StudioPalette.TextPrimary)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
        ) {
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(StudioPalette.AccentSubtleBg),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(HomeIcons.Upload, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(22.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(text = "Assets live inside projects", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                        Text(
                            text = if (projectCount == 0) {
                                "No projects on this device yet"
                            } else {
                                "$projectCount project${if (projectCount == 1) "" else "s"} on this device"
                            },
                            style = AppText.Secondary,
                            color = StudioPalette.TextMuted
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = "Media you import (images, video and audio) and elements you save are stored with the project they belong to. There is no separate device-wide asset library in this build, so nothing is invented here.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
                Spacer(Modifier.height(12.dp))
                StudioDivider()
                Spacer(Modifier.height(12.dp))
                AssetHintRow(number = "1", text = "Open a project in the Editor.")
                Spacer(Modifier.height(8.dp))
                AssetHintRow(number = "2", text = "Use Media or Audio in the editor tool dock to import files.")
                Spacer(Modifier.height(8.dp))
                AssetHintRow(number = "3", text = "Use the layer menu to save an element for reuse in that project.")
                Spacer(Modifier.height(16.dp))
                StudioButton(
                    text = "Open editor",
                    onClick = onOpenEditor,
                    fillWidth = true,
                    modifier = Modifier.height(50.dp)
                )
                Spacer(Modifier.height(10.dp))
                StudioButton(
                    text = "Browse projects",
                    onClick = onOpenProjects,
                    style = StudioButtonStyle.Secondary,
                    icon = HomeIcons.Folder,
                    fillWidth = true,
                    modifier = Modifier.height(50.dp)
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                Text(
                    text = "A shared asset library is not available in this build.",
                    style = AppText.Secondary,
                    color = StudioPalette.TextMuted,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.border(1.dp, StudioPalette.Divider, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AssetHintRow(number: String, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(StudioPalette.InputBg),
            contentAlignment = Alignment.Center
        ) {
            Text(text = number, style = AppText.Label, color = StudioPalette.Accent)
        }
        Spacer(Modifier.width(10.dp))
        Text(text = text, style = AppText.Body, color = StudioPalette.TextSecondary)
    }
}
