package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AiAgentPreferences
import com.example.model.AiContextPermissions
import com.example.model.AiToolPermission
import com.example.model.AgentBuildMode
import com.example.model.AgentEffortLevel
import com.example.model.ChatSession
import com.example.model.McpServerConfig
import com.example.model.SkillEntry
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioButtonStyle
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioDivider
import com.example.ui.components.StudioIconButton
import com.example.ui.components.StudioSegmentedControl
import com.example.ui.components.StudioSwitch
import com.example.ui.components.StudioTextField
import com.example.ui.components.studioClickable
import com.example.ui.icons.AppNavIcons
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.HomeIcons
import com.example.ui.icons.TextIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette

// ==================== SHARED SETTINGS BUILDING BLOCKS ====================

@Composable
internal fun SettingsSectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text.uppercase(),
        style = AppText.Metadata,
        color = StudioPalette.TextMuted,
        modifier = modifier.padding(start = 2.dp, bottom = 6.dp)
    )
}

@Composable
internal fun SettingsCard(
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    StudioCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        content = content
    )
}

@Composable
internal fun SettingToggleRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(
                text = title,
                style = AppText.BodyMedium,
                color = if (enabled) StudioPalette.TextPrimary else StudioPalette.TextMuted
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary
                )
            }
        }
        StudioSwitch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            enabled = enabled
        )
    }
}

@Composable
internal fun SettingInfoRow(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = StudioPalette.TextPrimary,
    mono: Boolean = false
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = AppText.Body,
            color = StudioPalette.TextSecondary,
            modifier = Modifier.weight(1f).padding(end = 12.dp)
        )
        Text(
            text = value,
            style = if (mono) AppText.Timecode else AppText.BodyMedium,
            color = valueColor,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
internal fun SettingActionRow(
    icon: ImageVector,
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioPalette.CardPanel)
            .border(1.dp, StudioPalette.Border, RoundedCornerShape(10.dp))
            .studioClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(StudioPalette.InputBg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(17.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(text = title, style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(text = subtitle, style = AppText.Secondary, color = StudioPalette.TextSecondary)
            }
        }
        Icon(ChromeIcons.ChevronRight, contentDescription = null, tint = StudioPalette.TextMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
internal fun NoticeBanner(
    text: String,
    modifier: Modifier = Modifier,
    tone: androidx.compose.ui.graphics.Color = StudioPalette.TextSecondary
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(StudioPalette.SecondaryPanel)
            .border(1.dp, StudioPalette.Border, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Icon(
            imageVector = AppNavIcons.Info,
            contentDescription = null,
            tint = tone,
            modifier = Modifier.size(16.dp).padding(top = 2.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(text = text, style = AppText.Secondary, color = tone)
    }
}

@Composable
internal fun SectionHeading(title: String, modifier: Modifier = Modifier) {
    Text(
        text = title,
        style = AppText.SectionTitle,
        color = StudioPalette.TextPrimary,
        modifier = modifier.padding(bottom = 8.dp)
    )
}

// ==================== SHARED CONTEXT PERMISSIONS ====================

@Composable
fun ContextPermissionsCard(
    permissions: AiContextPermissions,
    onPermissionsChange: (AiContextPermissions) -> Unit,
    modifier: Modifier = Modifier,
    showPreviewNote: Boolean = true
) {
    SettingsCard(modifier = modifier) {
        SettingToggleRow(
            title = "Project structure",
            subtitle = "Required for AI edits — project name, canvas size, layers and timeline layout",
            checked = permissions.projectStructure,
            onCheckedChange = { onPermissionsChange(permissions.copy(projectStructure = it)) }
        )
        StudioDivider()
        SettingToggleRow(
            title = "Selection and playhead",
            subtitle = "Include the selected layer and playhead time with each prompt",
            checked = permissions.selectionPlayhead,
            onCheckedChange = { onPermissionsChange(permissions.copy(selectionPlayhead = it)) }
        )
        StudioDivider()
        SettingToggleRow(
            title = "Preview frames",
            subtitle = "Not sent in this version — edits use the project structure and your prompt",
            checked = false,
            onCheckedChange = {},
            enabled = false
        )
        StudioDivider()
        SettingToggleRow(
            title = "Media analysis",
            subtitle = "Not sent in this version — media files stay on this device",
            checked = false,
            onCheckedChange = {},
            enabled = false
        )
        StudioDivider()
        SettingToggleRow(
            title = "Attachments",
            subtitle = "Not sent in this version — attachments aren't uploaded",
            checked = false,
            onCheckedChange = {},
            enabled = false
        )
        if (showPreviewNote) {
            Spacer(Modifier.height(8.dp))
            NoticeBanner("When you send a prompt, the prompt text, project structure (if enabled) and selection/playhead (if enabled) go to your selected AI provider. Preview frames, media files and attachments are not sent.")
        }
    }
}

// ==================== SHARED AI AGENT SETTINGS & CAPABILITIES ====================

/**
 * Shared between Settings → AI Agent and AI Studio → AI Settings & Capabilities.
 * Every control here is local session state; nothing calls a network or the AI runner.
 */
@Composable
fun AiAgentSettingsPanel(
    prefs: AiAgentPreferences,
    onPrefsChange: (AiAgentPreferences) -> Unit,
    permissions: AiContextPermissions,
    onPermissionsChange: (AiContextPermissions) -> Unit,
    toolPermissions: List<AiToolPermission>,
    onToggleToolPermission: (String) -> Unit,
    chatSessions: List<ChatSession>,
    providerSummary: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        NoticeBanner(
            text = "These preferences are stored on this device only. Cloud requests are sent to your selected provider only when you allow cloud AI processing and send a prompt from AI Studio.",
            tone = StudioPalette.TextSecondary
        )

        Spacer(Modifier.height(18.dp))
        SectionHeading("Editing behaviour")
        SettingsCard {
            Text(text = "Default build mode", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Applied when you open AI Studio. Build applies validated edits to the open project; Plan returns a read-only plan you can review first.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            val buildModes = AgentBuildMode.entries
            StudioSegmentedControl(
                options = buildModes.map { it.label },
                selectedIndex = buildModes.indexOf(prefs.defaultBuildMode).coerceAtLeast(0),
                onSelect = { idx ->
                    buildModes.getOrNull(idx)?.let { onPrefsChange(prefs.copy(defaultBuildMode = it)) }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            Text(text = "Default effort level", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Low is the fastest and is the default. Higher effort allows more reasoning steps when the selected model supports them.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            val efforts = AgentEffortLevel.entries
            StudioSegmentedControl(
                options = efforts.map { it.label },
                selectedIndex = efforts.indexOf(prefs.defaultEffortLevel).coerceAtLeast(0),
                onSelect = { idx ->
                    efforts.getOrNull(idx)?.let { onPrefsChange(prefs.copy(defaultEffortLevel = it)) }
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Selected provider: $providerSummary",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )

            if (toolPermissions.isNotEmpty()) {
                Spacer(Modifier.height(14.dp))
                StudioDivider()
                Spacer(Modifier.height(10.dp))
                Text(text = "Editing permissions", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "The agent blocks any draft that uses a disabled tool before it touches the project.",
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary
                )
                Spacer(Modifier.height(4.dp))
                toolPermissions.forEach { tool ->
                    SettingToggleRow(
                        title = tool.displayName,
                        subtitle = tool.description,
                        checked = tool.enabled,
                        onCheckedChange = { onToggleToolPermission(tool.id) }
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionHeading("Confirmation behaviour")
        SettingsCard {
            SettingToggleRow(
                title = "Ask before broad changes",
                subtitle = "Pause when a request would touch several layers or project settings",
                checked = prefs.askBeforeBroadChanges,
                onCheckedChange = { onPrefsChange(prefs.copy(askBeforeBroadChanges = it)) }
            )
            StudioDivider()
            SettingToggleRow(
                title = "Ask before destructive actions",
                subtitle = "Confirm before removing layers, effects or keyframes",
                checked = prefs.askBeforeDestructiveActions,
                onCheckedChange = { onPrefsChange(prefs.copy(askBeforeDestructiveActions = it)) }
            )
            StudioDivider()
            SettingToggleRow(
                title = "Ask before expensive actions",
                subtitle = "Confirm before long multi-step plans",
                checked = prefs.askBeforeExpensiveActions,
                onCheckedChange = { onPrefsChange(prefs.copy(askBeforeExpensiveActions = it)) }
            )
            StudioDivider()
            SettingToggleRow(
                title = "Minimal prompts for small edits",
                subtitle = "Prefer single-step edits for small requests",
                checked = prefs.minimalConfirmSmallEdits,
                onCheckedChange = { onPrefsChange(prefs.copy(minimalConfirmSmallEdits = it)) }
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Build mode applies validated drafts directly. Use Plan mode in the AI Studio composer for a read-only plan you can inspect and then apply as Build.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(18.dp))
        SectionHeading("Processing preferences")
        SettingsCard {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(StudioPalette.SecondaryPanel)
                    .padding(12.dp),
                verticalAlignment = Alignment.Top
            ) {
                Icon(AppNavIcons.Cloud, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(text = "Cloud processing notice", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = "When cloud AI processing is allowed, your prompt, project structure (name, canvas, layers, timeline) and selection/playhead (if enabled) are sent to your selected provider. Preview frames, media files and attachments are not sent in this version.",
                        style = AppText.Secondary,
                        color = StudioPalette.TextSecondary
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            SettingToggleRow(
                title = "Allow cloud AI processing",
                subtitle = "Explicit consent — off by default. Required before AI Studio sends prompts. Shared with Settings → Privacy & Permissions.",
                checked = prefs.cloudProcessingConsent,
                onCheckedChange = { onPrefsChange(prefs.copy(cloudProcessingConsent = it)) }
            )
            StudioDivider()
            SettingToggleRow(
                title = "Send preview frames with requests",
                subtitle = "Not sent in this version — edits use the project structure and your prompt text",
                checked = false,
                onCheckedChange = {},
                enabled = false
            )
            StudioDivider()
            SettingToggleRow(
                title = "Keep local history",
                subtitle = "Save chat sessions in History on this device. When off, new chats stay in memory for this session only.",
                checked = prefs.keepHistory,
                onCheckedChange = { onPrefsChange(prefs.copy(keepHistory = it)) }
            )
        }

        Spacer(Modifier.height(18.dp))
        SectionHeading("Project access & context permissions")
        ContextPermissionsCard(
            permissions = permissions,
            onPermissionsChange = onPermissionsChange
        )

        Spacer(Modifier.height(18.dp))
        SectionHeading("History & activity")
        SettingsCard {
            if (chatSessions.isEmpty()) {
                Text(
                    text = "No local chat history yet.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Sessions created in AI Studio appear here. History never leaves this device.",
                    style = AppText.Secondary,
                    color = StudioPalette.TextMuted
                )
            } else {
                Text(
                    text = "${chatSessions.size} local session${if (chatSessions.size == 1) "" else "s"} stored on this device",
                    style = AppText.Secondary,
                    color = StudioPalette.TextMuted
                )
                Spacer(Modifier.height(6.dp))
                chatSessions.take(4).forEachIndexed { index, session ->
                    if (index > 0) StudioDivider(Modifier.padding(vertical = 4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = session.title.ifBlank { "New Chat" },
                                style = AppText.BodyMedium,
                                color = StudioPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${session.messages.size} message${if (session.messages.size == 1) "" else "s"}",
                                style = AppText.Secondary,
                                color = StudioPalette.TextSecondary
                            )
                        }
                        if (session.pinned) {
                            StudioBadge(text = "Pinned", color = StudioPalette.TextSecondary)
                        }
                    }
                }
                if (chatSessions.size > 4) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "+${chatSessions.size - 4} more in AI Studio history",
                        style = AppText.Secondary,
                        color = StudioPalette.TextMuted
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionHeading("Capability information")
        SettingsCard {
            CapabilityRow(
                title = "Timeline editor",
                detail = "Shapes, text, media layers, effects, keyframes and MP4 export run on this device.",
                badge = "Available",
                badgeColor = StudioPalette.Success
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "AI editing and cloud providers",
                detail = "Sends prompts to your selected provider, validates the drafted JSON patch, and applies it atomically with undo and revert. Plan mode returns a read-only plan.",
                badge = "Available",
                badgeColor = StudioPalette.Success
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "MCP remote tools",
                detail = "Servers can be saved and probed. The assistant currently receives server names as context; live MCP tool calls are not executed yet.",
                badge = "Partial",
                badgeColor = StudioPalette.Warning
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "Unsupported project features",
                detail = "Scripted expressions, puppet/mesh deformation, 3D layers, motion tracking, optical flow and advanced particles are not part of the editor engine.",
                badge = "Not supported",
                badgeColor = StudioPalette.TextMuted
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "Voice and audio input",
                detail = "Speech input and real-time audio analysis are not available.",
                badge = "Not available",
                badgeColor = StudioPalette.TextMuted
            )
        }
    }
}

@Composable
internal fun CapabilityRow(
    title: String,
    detail: String,
    badge: String,
    badgeColor: androidx.compose.ui.graphics.Color
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(Modifier.weight(1f).padding(end = 10.dp)) {
            Text(text = title, style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(text = detail, style = AppText.Secondary, color = StudioPalette.TextSecondary)
        }
        StudioBadge(text = badge, color = badgeColor)
    }
}

// ==================== SHARED SKILLS & MCP PANEL ====================

/**
 * Skills and MCP management shared by AI Studio → AI Settings and Settings → MCP & Skills.
 * Local file import, GitHub raw-file fetch, MCP server saving and a real MCP initialize probe
 * all run for real. Live MCP tool invocation by the agent is not wired yet and is labelled so.
 */
@Composable
fun IntegrationsPanel(
    skills: List<SkillEntry>,
    onImportSkillUri: (android.net.Uri) -> Unit,
    onImportSkillFromGitHub: (String) -> Unit,
    onRemoveSkill: (String) -> Unit,
    mcpServers: List<McpServerConfig>,
    onAddMcpServer: (name: String, endpointUrl: String, transport: String, authHeader: String?) -> Unit,
    onRemoveMcpServer: (String) -> Unit,
    onNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    var githubUrl by remember { mutableStateOf("") }
    var mcpName by remember { mutableStateOf("") }
    var mcpEndpoint by remember { mutableStateOf("") }
    var mcpAuth by remember { mutableStateOf("") }
    var mcpTransportIndex by remember { mutableIntStateOf(0) }
    val transports = listOf("HTTP/SSE", "Streamable HTTP")

    val skillPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportSkillUri(uri)
    }

    Column(modifier = modifier.fillMaxWidth()) {
        SectionHeading("Skills")
        SettingsCard {
            Text(
                text = "Reusable Markdown instructions stored on this device. Up to 4 installed skills are included in the AI agent's prompt. Import from a local file or fetch a raw .md file from GitHub.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            if (skills.isEmpty()) {
                Text(
                    text = "No skills imported yet.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            } else {
                skills.forEachIndexed { index, skill ->
                    if (index > 0) StudioDivider(Modifier.padding(vertical = 6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = skill.name,
                                style = AppText.BodyMedium,
                                color = StudioPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = skill.source.ifBlank { "Local" },
                                style = AppText.Secondary,
                                color = StudioPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        StudioIconButton(
                            icon = ChromeIcons.Trash,
                            contentDescription = "Remove ${skill.name}",
                            onClick = { onRemoveSkill(skill.id) },
                            tint = StudioPalette.Error,
                            size = 36.dp,
                            iconSize = 18.dp
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Import skill file",
                onClick = { skillPicker.launch(arrayOf("*/*")) },
                icon = TextIcons.Import,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
            Spacer(Modifier.height(12.dp))
            StudioTextField(
                value = githubUrl,
                onValueChange = { githubUrl = it },
                label = "Import from GitHub URL",
                placeholder = "https://github.com/owner/repo/blob/main/skill.md",
                leadingIcon = HomeIcons.Link
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = "Fetch from GitHub",
                onClick = {
                    val url = githubUrl.trim()
                    if (url.isNotBlank()) {
                        onImportSkillFromGitHub(url)
                        githubUrl = ""
                    }
                },
                enabled = githubUrl.isNotBlank(),
                icon = HomeIcons.Download,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Fetches the raw skill.md over the network. Accepts github.com blob links or raw.githubusercontent.com links; a toast reports the real result.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(18.dp))
        SectionHeading("MCP servers")
        SettingsCard {
            Text(
                text = "Model Context Protocol servers add external tools. Saving sends a real MCP initialize request and shows the actual result. The agent currently receives server names as context; live MCP tool calls are not executed yet.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            if (mcpServers.isEmpty()) {
                Text(
                    text = "No MCP servers configured.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            } else {
                mcpServers.forEachIndexed { index, server ->
                    if (index > 0) StudioDivider(Modifier.padding(vertical = 6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = server.name,
                                style = AppText.BodyMedium,
                                color = StudioPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = server.endpointUrl,
                                style = AppText.Secondary,
                                color = StudioPalette.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(3.dp))
                            StudioBadge(
                                text = server.lastStatus.ifBlank { if (server.connected) "Previously connected" else "Not tested" },
                                color = if (server.connected) StudioPalette.Success else StudioPalette.TextSecondary
                            )
                        }
                        StudioIconButton(
                            icon = ChromeIcons.Trash,
                            contentDescription = "Remove ${server.name}",
                            onClick = { onRemoveMcpServer(server.id) },
                            tint = StudioPalette.Error,
                            size = 36.dp,
                            iconSize = 18.dp
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            StudioDivider()
            Spacer(Modifier.height(12.dp))
            Text(text = "Add & probe a server", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(8.dp))
            StudioTextField(
                value = mcpName,
                onValueChange = { mcpName = it },
                label = "Display name",
                placeholder = "My MCP server"
            )
            Spacer(Modifier.height(10.dp))
            StudioTextField(
                value = mcpEndpoint,
                onValueChange = { mcpEndpoint = it },
                label = "Endpoint URL",
                placeholder = "https://example.com/mcp"
            )
            Spacer(Modifier.height(10.dp))
            StudioTextField(
                value = mcpAuth,
                onValueChange = { mcpAuth = it },
                label = "Authorization header (optional)",
                placeholder = "Bearer …",
                singleLine = true
            )
            Spacer(Modifier.height(10.dp))
            StudioSegmentedControl(
                options = transports,
                selectedIndex = mcpTransportIndex,
                onSelect = { mcpTransportIndex = it },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Save & test connection",
                onClick = {
                    if (mcpEndpoint.isBlank()) {
                        onNotice("Enter an MCP endpoint URL first.")
                    } else {
                        onAddMcpServer(mcpName, mcpEndpoint, transports[mcpTransportIndex], mcpAuth.ifBlank { null })
                        mcpName = ""
                        mcpEndpoint = ""
                        mcpAuth = ""
                    }
                },
                enabled = mcpEndpoint.isNotBlank(),
                icon = HomeIcons.Plus,
                fillWidth = true
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "The probe sends an MCP initialize JSON-RPC request; the stored status is the real network result.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }
    }
}

