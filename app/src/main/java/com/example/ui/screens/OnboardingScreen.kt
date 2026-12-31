package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioButtonStyle
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.HomeIcons
import com.example.ui.icons.PanelIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette

private data class OnboardingPage(
    val icon: ImageVector,
    val title: String,
    val body: String,
    val points: List<Pair<ImageVector, String>>
)

private val onboardingPages = listOf(
    OnboardingPage(
        icon = HomeIcons.ProjectsTab,
        title = "Make things move.",
        body = "Build layered motion graphics with a timeline, keyframes and effects — all in one editor.",
        points = listOf(
            ChromeIcons.Play to "Animate any property with keyframes",
            PanelIcons.Effects to "Stack effects and tune every parameter",
            ChromeIcons.MediaTab to "Add images, video and audio"
        )
    ),
    OnboardingPage(
        icon = PanelIcons.Effects,
        title = "Effects, right where you need them.",
        body = "Browse the built-in effect library, save favourites, and adjust settings without leaving the timeline.",
        points = listOf(
            PanelIcons.Palette to "Colour, fill, stroke and shadow controls",
            PanelIcons.Easing to "Curve editor with easing presets",
            HomeIcons.Folder to "Organise layers into groups"
        )
    ),
    OnboardingPage(
        icon = HomeIcons.Export,
        title = "Ready when you are.",
        body = "Export your project as an MP4 in a few taps. Everything is saved on this device.",
        points = listOf(
            PanelIcons.Check to "Projects save automatically as you work",
            ChromeIcons.Copy to "Duplicate layers, styles and effects",
            ChromeIcons.Share to "Share project files between devices"
        )
    )
)

@Composable
fun OnboardingScreen(onComplete: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(0) }
    val current = onboardingPages[page]
    val isLast = page == onboardingPages.lastIndex

    BackHandler(enabled = page > 0) { page -= 1 }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AppMark(size = 30.dp)
            Spacer(Modifier.width(10.dp))
            Text(text = "AI Motion", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
            Spacer(Modifier.weight(1f))
            if (!isLast) {
                StudioButton(
                    text = "Skip",
                    onClick = onComplete,
                    style = StudioButtonStyle.Ghost
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(vertical = 24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(StudioPalette.AccentSubtleBg)
                    .border(1.dp, StudioPalette.Border, RoundedCornerShape(18.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = current.icon,
                    contentDescription = null,
                    tint = StudioPalette.Accent,
                    modifier = Modifier.size(28.dp)
                )
            }
            Spacer(Modifier.height(22.dp))
            Text(
                text = current.title,
                style = AppText.ScreenTitle,
                color = StudioPalette.TextPrimary
            )
            Spacer(Modifier.height(10.dp))
            Text(
                text = current.body,
                style = AppText.Body,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(26.dp))
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                current.points.forEach { (icon, label) ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(StudioPalette.CardPanel)
                                .border(1.dp, StudioPalette.Border, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(icon, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(14.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(text = label, style = AppText.Body, color = StudioPalette.TextPrimary)
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            onboardingPages.indices.forEach { index ->
                val active = index == page
                Box(
                    modifier = Modifier
                        .padding(horizontal = 4.dp)
                        .size(width = if (active) 22.dp else 7.dp, height = 7.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(if (active) StudioPalette.Accent else StudioPalette.Border)
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (page > 0) {
                StudioButton(
                    text = "Back",
                    onClick = { page -= 1 },
                    style = StudioButtonStyle.Secondary
                )
            }
            Spacer(Modifier.weight(1f))
            StudioButton(
                text = if (isLast) "Start creating" else "Next",
                onClick = {
                    if (isLast) onComplete() else page += 1
                },
                style = StudioButtonStyle.Primary
            )
        }
    }
}

/** Small app mark drawn in the studio palette. Purely decorative. */
@Composable
fun AppMark(size: Dp = 30.dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val side = this.size.minDimension
        val r = side * 0.24f
        drawRoundRect(
            color = StudioPalette.Accent,
            topLeft = Offset.Zero,
            size = this.size,
            cornerRadius = CornerRadius(r, r)
        )
        val w = this.size.width
        val h = this.size.height
        val triangle = Path().apply {
            moveTo(w * 0.38f, h * 0.28f)
            lineTo(w * 0.74f, h * 0.5f)
            lineTo(w * 0.38f, h * 0.72f)
            close()
        }
        drawPath(triangle, StudioPalette.OnAccent)
        drawPath(
            triangle,
            StudioPalette.OnAccent,
            style = Stroke(width = side * 0.05f)
        )
    }
}
