package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AppBottomTab
import com.example.ui.icons.AppNavIcons
import com.example.ui.icons.ChromeIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette

private fun iconForTab(tab: AppBottomTab): ImageVector = when (tab) {
    AppBottomTab.HOME -> AppNavIcons.Home
    AppBottomTab.PROJECTS -> AppNavIcons.Projects
    AppBottomTab.AI_STUDIO -> AppNavIcons.AiStudio
    AppBottomTab.ASSETS -> AppNavIcons.Assets
    AppBottomTab.SETTINGS -> ChromeIcons.Gear
}

/**
 * The single persistent bottom navigation of the app shell.
 *
 * Spec: order Home, Projects, AI Studio, Assets, Settings; 56 dp tall + system inset;
 * #17191D background with a 1 dp #30343B top divider; line icon + 10 sp label; active item uses
 * #91A9C9 with a subtle #303B49 indicator. It is never rendered inside the AI Studio route.
 */
@Composable
fun AppBottomNav(
    activeTab: AppBottomTab,
    onSelectTab: (AppBottomTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(StudioPalette.MainBg)
            .navigationBarsPadding()
            .testTag("app_bottom_nav")
    ) {
        StudioDivider(color = StudioPalette.Divider)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            AppBottomTab.entries.forEach { tab ->
                val selected = tab == activeTab
                val tint = if (selected) StudioPalette.Accent else StudioPalette.TextSecondary
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .padding(horizontal = 2.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) StudioPalette.AccentSubtleBg else Color.Transparent)
                        .studioClickable(role = Role.Tab) { onSelectTab(tab) }
                        .testTag("app_nav_${tab.name.lowercase()}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = iconForTab(tab),
                        contentDescription = tab.label,
                        tint = tint,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = tab.label,
                        style = AppText.Metadata,
                        color = tint,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }
    }
}

/** Convenience helper rendering the bottom nav only while the IME is closed. */
@Composable
fun AppBottomNavSlot(
    visible: Boolean,
    activeTab: AppBottomTab,
    onSelectTab: (AppBottomTab) -> Unit
) {
    if (visible) {
        AppBottomNav(activeTab = activeTab, onSelectTab = onSelectTab)
    } else {
        Box(Modifier.fillMaxWidth())
    }
}
