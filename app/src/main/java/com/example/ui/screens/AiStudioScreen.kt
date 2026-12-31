package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AgentBuildMode
import com.example.model.AgentEffortLevel
import com.example.model.AiJobPhase
import com.example.model.AiStudioView
import com.example.model.BuiltInProviderType
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.LayerType
import com.example.model.WorkedStep
import com.example.model.WorkedStepStatus
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioBottomSheet
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioButtonStyle
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioChip
import com.example.ui.components.StudioDialog
import com.example.ui.components.StudioDivider
import com.example.ui.components.StudioIconButton
import com.example.ui.components.StudioProgressBar
import com.example.ui.components.StudioSegmentedControl
import com.example.ui.components.StudioSwitch
import com.example.ui.components.StudioTextField
import com.example.ui.components.studioClickable
import com.example.ui.icons.AppNavIcons
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.HomeIcons
import com.example.ui.icons.PanelIcons
import com.example.ui.icons.TextIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette
import com.example.viewmodel.AppMode
import com.example.viewmodel.AppViewModel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

private val CONFIRMABLE_PHASES = setOf(
    AiJobPhase.PREPARING,
    AiJobPhase.PLANNING,
    AiJobPhase.DRAFTING,
    AiJobPhase.VALIDATING,
    AiJobPhase.COMMITTING,
    AiJobPhase.RELOADING
)

@Composable
fun AiStudioScreen(viewModel: AppViewModel) {
    val stack by viewModel.aiStudioStack.collectAsStateWithLifecycle()
    val origin by viewModel.aiStudioOrigin.collectAsStateWithLifecycle()
    val currentView = stack.lastOrNull() ?: AiStudioView.MAIN
    val originLabel = aiStudioOriginLabel(origin)
    val onBack: () -> Unit = { viewModel.aiStudioBack() }

    var historyOpen by remember { mutableStateOf(false) }

    // Both the top-left arrow and system Back call the exact same stack operation.
    BackHandler(enabled = !historyOpen) { viewModel.aiStudioBack() }

    when (currentView) {
        AiStudioView.MAIN -> AiStudioMainView(
            viewModel = viewModel,
            originLabel = originLabel,
            onBack = onBack,
            onOpenHistory = { historyOpen = true }
        )
        AiStudioView.PLAN -> AiStudioPlanView(viewModel, originLabel, onBack)
        AiStudioView.PROGRESS -> AiStudioProgressView(viewModel, originLabel, onBack)
        AiStudioView.CONTEXT -> AiStudioContextView(viewModel, originLabel, onBack)
        AiStudioView.RESULT -> AiStudioResultView(viewModel, originLabel, onBack)
        AiStudioView.SETTINGS -> AiStudioSettingsView(viewModel, originLabel, onBack)
    }

    if (historyOpen) {
        val sessions by viewModel.chatSessions.collectAsStateWithLifecycle()
        AiStudioHistorySheet(
            viewModel = viewModel,
            sessions = sessions,
            onDismiss = { historyOpen = false }
        )
    }
}

/**
 * AI Studio never shows the bottom navigation. When the keyboard is closed it pads for the
 * system navigation bar; when the keyboard is open it pads by the IME height instead so the
 * composer sits directly above the keyboard without a double inset.
 */
@Composable
private fun Modifier.aiStudioBottomInset(): Modifier {
    val density = LocalDensity.current
    val imeVisible = WindowInsets.ime.getBottom(density) > 0
    return this.then(if (imeVisible) Modifier.imePadding() else Modifier.navigationBarsPadding())
}

private fun aiStudioOriginLabel(mode: AppMode): String = when (mode) {
    AppMode.EDITOR, AppMode.AGENT -> "Editor"
    AppMode.HOME -> "Home"
    AppMode.PROJECTS -> "Projects"
    AppMode.ASSETS -> "Assets"
    AppMode.SETTINGS -> "Settings"
}

@Composable
private fun AiStudioTopBar(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    actions: @Composable () -> Unit = {}
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(StudioPalette.CardPanel)
            .padding(horizontal = 6.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        StudioIconButton(
            icon = ChromeIcons.Back,
            contentDescription = "Back",
            onClick = onBack,
            tint = StudioPalette.Accent,
            modifier = Modifier.testTag("ai_studio_back")
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        ) {
            Text(
                text = title,
                style = AppText.ScreenTitle,
                color = StudioPalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) { actions() }
    }
}

@Composable
private fun AiStudioSubScaffold(
    title: String,
    subtitle: String?,
    onBack: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .aiStudioBottomInset()
    ) {
        AiStudioTopBar(title = title, subtitle = subtitle, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ==================== MAIN CHAT WORKSPACE ====================

@Composable
private fun AiStudioMainView(
    viewModel: AppViewModel,
    originLabel: String,
    onBack: () -> Unit,
    onOpenHistory: () -> Unit
) {
    val activeProject by viewModel.activeProject.collectAsStateWithLifecycle()
    val selectedLayerId by viewModel.selectedLayerId.collectAsStateWithLifecycle()
    val playheadMs by viewModel.playheadMs.collectAsStateWithLifecycle()
    val messages by viewModel.currentMessages.collectAsStateWithLifecycle()
    val buildMode by viewModel.buildMode.collectAsStateWithLifecycle()
    val effortLevel by viewModel.effortLevel.collectAsStateWithLifecycle()
    val pendingAttachment by viewModel.pendingAttachmentName.collectAsStateWithLifecycle()
    val aiPhase by viewModel.aiJobPhase.collectAsStateWithLifecycle()
    val liveSteps by viewModel.liveWorkedSteps.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val selectedProviderId by viewModel.selectedProviderId.collectAsStateWithLifecycle()
    val selectedModelId by viewModel.selectedModelId.collectAsStateWithLifecycle()
    val agentPrefs by viewModel.agentPrefs.collectAsStateWithLifecycle()
    val contextPermissions by viewModel.contextPermissions.collectAsStateWithLifecycle()

    val selectedLayerName = activeProject?.layers?.firstOrNull { it.id == selectedLayerId }?.name
    val provider = providers.firstOrNull { it.id == selectedProviderId } ?: providers.firstOrNull()
    val activeModelId = selectedModelId.ifBlank { provider?.selectedModel.orEmpty() }
    val needsApiKey = provider != null &&
        provider.type != BuiltInProviderType.GOOGLE_BUILTIN &&
        !provider.hasApiKey
    val cloudConsent = agentPrefs.cloudProcessingConsent
    val projectStructureAllowed = contextPermissions.projectStructure
    val isRunning = aiPhase in CONFIRMABLE_PHASES

    var composerText by remember { mutableStateOf("") }
    var localNotice by remember { mutableStateOf<String?>(null) }
    val chatScrollState = rememberScrollState()

    // Keep the newest reply/live step in view while a job runs or finishes.
    LaunchedEffect(messages.size, isRunning, liveSteps.size) {
        if (messages.isNotEmpty() || isRunning) {
            delay(60)
            chatScrollState.animateScrollTo(chatScrollState.maxValue)
        }
    }

    fun submitPrompt() {
        val text = composerText.trim()
        if (text.isEmpty() || isRunning) return
        val reason = viewModel.aiPrerequisiteMessage()
        if (reason != null) {
            localNotice = reason
            return
        }
        if (needsApiKey) {
            localNotice = "Add an API key for ${provider?.name ?: "the selected provider"} in Settings → AI Provider before sending."
            return
        }
        localNotice = null
        composerText = ""
        viewModel.sendChatPrompt(text)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .aiStudioBottomInset()
    ) {
        AiStudioTopBar(
            title = "AI Studio",
            subtitle = "From $originLabel · ${activeProject?.name ?: "No project open"}",
            onBack = onBack
        ) {
            StudioIconButton(
                icon = TextIcons.Recent,
                contentDescription = "Chat history",
                onClick = onOpenHistory,
                modifier = Modifier.testTag("ai_studio_history")
            )
            StudioIconButton(
                icon = ChromeIcons.Gear,
                contentDescription = "AI settings and capabilities",
                onClick = { viewModel.pushAiStudioView(AiStudioView.SETTINGS) },
                modifier = Modifier.testTag("ai_studio_settings")
            )
        }

        AiStudioContextStrip(
            projectName = activeProject?.name,
            selectedLayerName = selectedLayerName,
            playheadMs = playheadMs,
            originLabel = originLabel
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(chatScrollState)
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            if (messages.isEmpty() && !isRunning) {
                StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .background(StudioPalette.AccentSubtleBg),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(AppNavIcons.AiStudio, contentDescription = null, tint = StudioPalette.Accent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(text = "Describe the edit you want", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                            Text(
                                text = "${provider?.name ?: "No provider"} · $originLabel",
                                style = AppText.Secondary,
                                color = StudioPalette.TextMuted
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = "Describe a change in plain words. Build mode sends your prompt to the selected provider, validates the returned JSON edit and applies it atomically to '${activeProject?.name ?: "a new project"}'. Plan mode returns a read-only plan you can review first.",
                        style = AppText.Body,
                        color = StudioPalette.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    val providerLine = when {
                        provider == null -> "No AI provider configured. Open Settings → AI Provider."
                        needsApiKey -> "${provider.name} needs an API key. Open Settings → AI Provider to add one."
                        else -> "Provider: ${provider.name} · model: ${activeModelId.ifBlank { "default" }}"
                    }
                    NoticeBanner(
                        text = providerLine,
                        tone = if (provider == null || needsApiKey) StudioPalette.Warning else StudioPalette.TextSecondary
                    )
                    if (provider?.type == BuiltInProviderType.GOOGLE_BUILTIN) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "Built-in Gemini uses Firebase App Check. If a request fails with an App Check error, open AI Provider and use Google (API Key), OpenAI or Claude with an API key.",
                            style = AppText.Secondary,
                            color = StudioPalette.TextMuted
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(text = "Try a prompt idea", style = AppText.Label, color = StudioPalette.TextMuted)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(
                            "Add a pink circle in the center",
                            "Fade in the selected layer",
                            "Make the title glow"
                        ).forEach { idea ->
                            StudioChip(
                                text = idea,
                                selected = composerText == idea,
                                onClick = {
                                    composerText = idea
                                    localNotice = null
                                }
                            )
                        }
                    }
                }
            } else {
                messages.forEach { message ->
                    AiChatMessageCard(
                        message = message,
                        onRetry = if (message.phase == AiJobPhase.FAILED && !isRunning) {
                            { viewModel.retryLastUserPrompt() }
                        } else {
                            null
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                }
            }

            if (isRunning) {
                Spacer(Modifier.height(6.dp))
                StudioCard(
                    modifier = Modifier.fillMaxWidth().testTag("ai_live_job_card"),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "AI Motion is working",
                            style = AppText.SectionTitle,
                            color = StudioPalette.TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        StudioBadge(text = aiPhase.label, color = StudioPalette.Accent)
                    }
                    Spacer(Modifier.height(8.dp))
                    StudioProgressBar(progress = aiPhaseProgress(aiPhase))
                    Spacer(Modifier.height(8.dp))
                    if (liveSteps.isEmpty()) {
                        Text(
                            text = "Preparing the request…",
                            style = AppText.Secondary,
                            color = StudioPalette.TextSecondary
                        )
                    } else {
                        liveSteps.takeLast(6).forEach { step -> WorkedStepRow(step) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        StudioButton(
                            text = "Cancel",
                            onClick = { viewModel.cancelAiJob() },
                            style = StudioButtonStyle.Secondary,
                            modifier = Modifier.weight(1f)
                        )
                        StudioButton(
                            text = "Open progress",
                            onClick = { viewModel.pushAiStudioView(AiStudioView.PROGRESS) },
                            style = StudioButtonStyle.Ghost,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Workspace views stay reachable whether or not the current chat has messages.
            Spacer(Modifier.height(16.dp))
            SectionHeading("Workspace views")
            val workspaceViews = listOf(
                Triple(AiStudioView.PLAN, "Plan & Confirmation", "Review the last plan and apply it as Build"),
                Triple(AiStudioView.PROGRESS, "Live Execution & Progress", "Follow each step while an edit is running"),
                Triple(AiStudioView.CONTEXT, "Project Understanding & Context", "See what the assistant reads from your project"),
                Triple(AiStudioView.RESULT, "Generated Result & Review", "Inspect replies, changes and previous AI versions"),
                Triple(AiStudioView.SETTINGS, "AI Settings & Capabilities", "Consent, behaviour, permissions, skills and MCP")
            )
            workspaceViews.forEachIndexed { index, (view, title, description) ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                SettingActionRow(
                    icon = when (view) {
                        AiStudioView.PLAN -> TextIcons.Tick
                        AiStudioView.PROGRESS -> PanelIcons.Speed
                        AiStudioView.CONTEXT -> AppNavIcons.Projects
                        AiStudioView.RESULT -> HomeIcons.Export
                        else -> ChromeIcons.Gear
                    },
                    title = title,
                    subtitle = description,
                    onClick = { viewModel.pushAiStudioView(view) },
                    modifier = Modifier.testTag("ai_view_${view.name.lowercase()}")
                )
            }
            Spacer(Modifier.height(8.dp))
        }

        // Composer docked above the keyboard and safe area; no bottom navigation beneath it.
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(StudioPalette.CardPanel)
                .padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            StudioDivider(Modifier.padding(bottom = 8.dp))

            if (!cloudConsent) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioPalette.Warning.copy(alpha = 0.12f))
                        .border(1.dp, StudioPalette.Warning.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(AppNavIcons.Cloud, contentDescription = null, tint = StudioPalette.Warning, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Allow cloud AI processing to send prompts",
                        style = AppText.Secondary,
                        color = StudioPalette.Warning,
                        modifier = Modifier.weight(1f)
                    )
                    StudioSwitch(
                        checked = false,
                        onCheckedChange = { viewModel.updateAgentPrefs(agentPrefs.copy(cloudProcessingConsent = it)) },
                        modifier = Modifier.testTag("ai_composer_consent_switch")
                    )
                }
                Spacer(Modifier.height(6.dp))
            }
            if (!projectStructureAllowed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Project structure access is off in AI context permissions.",
                        style = AppText.Secondary,
                        color = StudioPalette.Warning,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Open settings",
                        style = AppText.Label,
                        color = StudioPalette.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .studioClickable { viewModel.pushAiStudioView(AiStudioView.SETTINGS) }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }
            }
            if (needsApiKey) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${provider?.name ?: "Selected provider"} API key is missing.",
                        style = AppText.Secondary,
                        color = StudioPalette.Warning,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "Open AI Provider",
                        style = AppText.Label,
                        color = StudioPalette.Accent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .studioClickable { viewModel.openProviderSettings() }
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag("ai_composer_open_provider")
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(text = "Mode", style = AppText.Metadata, color = StudioPalette.TextMuted)
                AgentBuildMode.entries.forEach { mode ->
                    StudioChip(
                        text = mode.label,
                        selected = buildMode == mode,
                        onClick = { viewModel.setBuildMode(mode) },
                        enabled = !isRunning
                    )
                }
                Spacer(Modifier.width(4.dp))
                Text(text = "Effort", style = AppText.Metadata, color = StudioPalette.TextMuted)
                AgentEffortLevel.entries.forEach { level ->
                    StudioChip(
                        text = level.label,
                        selected = effortLevel == level,
                        onClick = { viewModel.setEffortLevel(level) },
                        enabled = !isRunning
                    )
                }
            }

            if (pendingAttachment != null) {
                Spacer(Modifier.height(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StudioBadge(text = "Attachment: $pendingAttachment", color = StudioPalette.Accent)
                    Spacer(Modifier.width(6.dp))
                    StudioIconButton(
                        icon = ChromeIcons.Close,
                        contentDescription = "Remove attachment",
                        onClick = { viewModel.setPendingAttachment(null) },
                        size = 24.dp,
                        iconSize = 12.dp
                    )
                }
            }

            if (localNotice != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = localNotice.orEmpty(),
                    style = AppText.Secondary,
                    color = StudioPalette.Warning,
                    modifier = Modifier.testTag("ai_composer_notice")
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                StudioIconButton(
                    icon = HomeIcons.Upload,
                    contentDescription = "Attach a file",
                    onClick = {
                        viewModel.showToast("Attachments aren't supported in this version. Edits use your prompt and project structure.")
                    },
                    enabled = !isRunning,
                    tint = StudioPalette.TextSecondary,
                    bordered = true,
                    background = StudioPalette.InputBg,
                    size = 44.dp
                )
                Spacer(Modifier.width(8.dp))
                StudioTextField(
                    value = composerText,
                    onValueChange = {
                        composerText = it
                        if (it.isBlank()) localNotice = null
                    },
                    placeholder = if (isRunning) "AI is working…" else "Describe an edit…",
                    singleLine = false,
                    minLines = 1,
                    enabled = !isRunning,
                    modifier = Modifier.weight(1f).testTag("ai_composer_input")
                )
                Spacer(Modifier.width(8.dp))
                if (isRunning) {
                    StudioIconButton(
                        icon = ChromeIcons.Close,
                        contentDescription = "Cancel AI job",
                        onClick = { viewModel.cancelAiJob() },
                        tint = StudioPalette.Error,
                        background = StudioPalette.InputBg,
                        bordered = true,
                        size = 44.dp,
                        modifier = Modifier.testTag("ai_composer_cancel")
                    )
                } else {
                    StudioIconButton(
                        icon = AppNavIcons.Send,
                        contentDescription = "Send prompt",
                        onClick = { submitPrompt() },
                        enabled = composerText.isNotBlank(),
                        tint = if (composerText.isNotBlank()) StudioPalette.Accent else StudioPalette.TextMuted,
                        background = if (composerText.isNotBlank()) StudioPalette.AccentSubtleBg else StudioPalette.InputBg,
                        bordered = true,
                        size = 44.dp,
                        modifier = Modifier.testTag("ai_composer_send")
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isRunning) {
                    "Working with ${provider?.name ?: "your provider"} · ${activeModelId.ifBlank { "default model" }}"
                } else {
                    "Runs on ${provider?.name ?: "no provider"} · ${activeModelId.ifBlank { "default model" }} · edits apply to the open project"
                },
                style = AppText.Metadata,
                color = StudioPalette.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun aiPhaseProgress(phase: AiJobPhase): Float = when (phase) {
    AiJobPhase.PREPARING -> 0.08f
    AiJobPhase.PLANNING -> 0.25f
    AiJobPhase.DRAFTING -> 0.55f
    AiJobPhase.VALIDATING -> 0.72f
    AiJobPhase.COMMITTING -> 0.86f
    AiJobPhase.RELOADING -> 0.95f
    AiJobPhase.DONE -> 1f
    else -> 0f
}

@Composable
private fun AiStudioContextStrip(
    projectName: String?,
    selectedLayerName: String?,
    playheadMs: Long,
    originLabel: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StudioPalette.SecondaryPanel)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ContextPill(text = projectName ?: "No project open", accent = true)
        ContextPill(text = selectedLayerName ?: "No layer selected")
        ContextPill(text = formatAiTimecode(playheadMs), mono = true)
        ContextPill(text = "From $originLabel")
    }
}

@Composable
private fun ContextPill(text: String, accent: Boolean = false, mono: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (accent) StudioPalette.AccentSubtleBg else StudioPalette.CardPanel)
            .border(1.dp, StudioPalette.Border, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = if (mono) AppText.Timecode else AppText.Label,
            color = if (accent) StudioPalette.Accent else StudioPalette.TextSecondary,
            maxLines = 1
        )
    }
}

@Composable
private fun AiChatMessageCard(message: ChatMessage, onRetry: (() -> Unit)? = null) {
    if (message.isUser) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
            horizontalArrangement = Arrangement.End
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(StudioPalette.AccentSubtleBg)
                    .border(1.dp, StudioPalette.Border, RoundedCornerShape(12.dp))
                    .padding(12.dp)
            ) {
                Text(text = message.text, style = AppText.Body, color = StudioPalette.TextPrimary)
                if (!message.attachmentName.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(text = "Attachment: ${message.attachmentName}", style = AppText.Secondary, color = StudioPalette.TextSecondary)
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestampMs)),
                    style = AppText.Metadata,
                    color = StudioPalette.TextMuted
                )
            }
        }
    } else {
        StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(text = "AI Motion", style = AppText.Label, color = StudioPalette.Accent)
                Spacer(Modifier.weight(1f))
                StudioBadge(
                    text = message.phase.label,
                    color = when (message.phase) {
                        AiJobPhase.DONE -> StudioPalette.Success
                        AiJobPhase.FAILED -> StudioPalette.Error
                        AiJobPhase.CANCELLED -> StudioPalette.Warning
                        else -> StudioPalette.TextSecondary
                    }
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = message.text.ifBlank { "No reply text was recorded." },
                style = AppText.Body,
                color = StudioPalette.TextPrimary
            )
            if (!message.errorMessage.isNullOrBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(text = message.errorMessage.orEmpty(), style = AppText.Secondary, color = StudioPalette.Error)
            }
            if (message.workedSteps.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                message.workedSteps.forEach { step -> WorkedStepRow(step) }
            }
            if (message.changeCards.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                message.changeCards.forEach { card ->
                    Row(modifier = Modifier.padding(vertical = 2.dp), verticalAlignment = Alignment.Top) {
                        Icon(AppNavIcons.Check, contentDescription = null, tint = StudioPalette.Success, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "${card.layerName}: ${card.description}",
                            style = AppText.Secondary,
                            color = StudioPalette.TextSecondary
                        )
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = "${message.workedSteps.size} steps · ${message.toolCallCount} tool calls · ${message.totalDurationMs} ms",
                style = AppText.Metadata,
                color = StudioPalette.TextMuted
            )
            if (message.phase == AiJobPhase.FAILED && onRetry != null) {
                Spacer(Modifier.height(8.dp))
                StudioButton(
                    text = "Retry",
                    onClick = onRetry,
                    icon = TextIcons.Recent,
                    style = StudioButtonStyle.Secondary
                )
            }
        }
    }
}

@Composable
private fun WorkedStepRow(step: WorkedStep) {
    val statusColor = when (step.status) {
        WorkedStepStatus.SUCCEEDED -> StudioPalette.Success
        WorkedStepStatus.FAILED -> StudioPalette.Error
        WorkedStepStatus.RUNNING -> StudioPalette.Accent
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 5.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 5.dp)
                .size(7.dp)
                .clip(CircleShape)
                .background(statusColor)
        )
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(text = step.title, style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            if (step.detail.isNotBlank()) {
                Text(text = step.detail, style = AppText.Secondary, color = StudioPalette.TextSecondary)
            }
            if (step.durationMs > 0L) {
                Text(text = "${step.durationMs} ms", style = AppText.Metadata, color = StudioPalette.TextMuted)
            }
        }
        StudioBadge(
            text = step.status.name.lowercase().replaceFirstChar { it.uppercase() },
            color = statusColor
        )
    }
}

// ==================== HISTORY SHEET ====================

@Composable
private fun AiStudioHistorySheet(
    viewModel: AppViewModel,
    sessions: List<ChatSession>,
    onDismiss: () -> Unit
) {
    var renameTarget by remember { mutableStateOf<ChatSession?>(null) }
    var renameText by remember { mutableStateOf("") }

    StudioBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text = "Chat history", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                    Text(
                        text = "${sessions.size} local session${if (sessions.size == 1) "" else "s"} on this device",
                        style = AppText.Secondary,
                        color = StudioPalette.TextSecondary
                    )
                }
                StudioButton(
                    text = "New chat",
                    onClick = {
                        viewModel.startNewChat()
                        onDismiss()
                    },
                    style = StudioButtonStyle.Secondary,
                    icon = HomeIcons.Plus
                )
            }
            Spacer(Modifier.height(12.dp))
            StudioDivider()
            Spacer(Modifier.height(8.dp))
            if (sessions.isEmpty()) {
                Text(
                    text = "No saved chats yet. Sessions you start will be listed here.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                Column(modifier = Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                    sessions.forEachIndexed { index, session ->
                        if (index > 0) StudioDivider(Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .then(
                                    Modifier.studioClickable {
                                        viewModel.selectChatSession(session.id)
                                        onDismiss()
                                    }
                                )
                                .padding(vertical = 8.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f).padding(end = 6.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = session.title.ifBlank { "New Chat" },
                                        style = AppText.BodyMedium,
                                        color = StudioPalette.TextPrimary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (session.pinned) {
                                        Spacer(Modifier.width(6.dp))
                                        StudioBadge(text = "Pinned", color = StudioPalette.TextSecondary)
                                    }
                                }
                                Text(
                                    text = "${session.messages.size} message${if (session.messages.size == 1) "" else "s"} · ${
                                        SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(session.updatedAtMs))
                                    }",
                                    style = AppText.Secondary,
                                    color = StudioPalette.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            StudioIconButton(
                                icon = PanelIcons.Pin,
                                contentDescription = if (session.pinned) "Unpin chat" else "Pin chat",
                                onClick = { viewModel.pinChatSession(session.id) },
                                active = session.pinned,
                                size = 34.dp,
                                iconSize = 16.dp
                            )
                            StudioIconButton(
                                icon = ChromeIcons.Pencil,
                                contentDescription = "Rename chat",
                                onClick = {
                                    renameTarget = session
                                    renameText = session.title.ifBlank { "New Chat" }
                                },
                                size = 34.dp,
                                iconSize = 16.dp
                            )
                            StudioIconButton(
                                icon = ChromeIcons.Trash,
                                contentDescription = "Delete chat",
                                onClick = { viewModel.deleteChatSession(session.id) },
                                tint = StudioPalette.Error,
                                size = 34.dp,
                                iconSize = 16.dp
                            )
                        }
                    }
                }
            }
        }
    }

    renameTarget?.let { target ->
        StudioDialog(
            onDismissRequest = { renameTarget = null },
            title = "Rename chat",
            dismissText = "Cancel",
            confirmText = "Save",
            confirmEnabled = renameText.isNotBlank(),
            onConfirm = {
                viewModel.renameChatSession(target.id, renameText.trim())
                renameTarget = null
            }
        ) {
            StudioTextField(
                value = renameText,
                onValueChange = { renameText = it },
                placeholder = "Chat title",
                singleLine = true
            )
        }
    }
}

// ==================== PLAN & CONFIRMATION ====================

@Composable
private fun AiStudioPlanView(viewModel: AppViewModel, originLabel: String, onBack: () -> Unit) {
    val phase by viewModel.aiJobPhase.collectAsStateWithLifecycle()
    val liveSteps by viewModel.liveWorkedSteps.collectAsStateWithLifecycle()
    val messages by viewModel.currentMessages.collectAsStateWithLifecycle()
    val prefs by viewModel.agentPrefs.collectAsStateWithLifecycle()
    val isRunning = phase in CONFIRMABLE_PHASES
    val lastAssistant = messages.lastOrNull { !it.isUser }
    val lastUserPrompt = messages.lastOrNull { it.isUser }?.text
    val steps = if (isRunning) liveSteps else (lastAssistant?.workedSteps ?: emptyList())
    val planSummary = steps.lastOrNull { it.title == "Plan steps" || it.title == "Fast plan" }?.detail
        ?: lastAssistant?.text
    val planReady = lastAssistant != null && lastAssistant.phase == AiJobPhase.DONE && lastUserPrompt != null
    val shownPhase = if (isRunning) phase else lastAssistant?.phase ?: AiJobPhase.IDLE

    AiStudioSubScaffold(
        title = "Plan & Confirmation",
        subtitle = "From $originLabel · review the plan before editing",
        onBack = onBack
    ) {
        NoticeBanner("Plan mode asks the selected model for a plan without touching the project. Review it below, then tap Apply as Build to run the same prompt in Build mode, where the returned JSON edit is validated and committed atomically.")
        Spacer(Modifier.height(14.dp))

        SectionHeading("Latest plan")
        SettingsCard {
            SettingInfoRow(title = "Phase", value = shownPhase.label, mono = true)
            StudioDivider()
            SettingInfoRow(title = "Plan steps", value = steps.count { !it.isThought }.toString())
            StudioDivider()
            SettingInfoRow(
                title = "Project changes",
                value = if (planReady) "Not applied (Plan mode)" else "None"
            )
        }

        Spacer(Modifier.height(12.dp))
        if (lastAssistant == null && !isRunning) {
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Text(text = "No plan yet", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Switch the AI Studio composer to Plan mode and describe the edit you want. The model's read-only plan appears here with its reasoning steps and summary.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            }
        } else {
            SettingsCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = if (isRunning) "Live plan" else "Plan summary",
                        style = AppText.BodyMedium,
                        color = StudioPalette.TextPrimary,
                        modifier = Modifier.weight(1f)
                    )
                    StudioBadge(text = shownPhase.label, color = if (shownPhase == AiJobPhase.DONE) StudioPalette.Success else StudioPalette.Accent)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = planSummary ?: "The model has not returned a plan summary yet.",
                    style = AppText.Body,
                    color = StudioPalette.TextPrimary
                )
                if (steps.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    StudioDivider()
                    Spacer(Modifier.height(6.dp))
                    steps.forEach { step -> WorkedStepRow(step) }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Apply this plan")
        SettingsCard {
            Text(
                text = if (lastUserPrompt != null) {
                    "Prompt: \"$lastUserPrompt\""
                } else {
                    "No prompt has been sent in this chat yet."
                },
                style = AppText.BodyMedium,
                color = StudioPalette.TextPrimary
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Apply as Build re-runs the same prompt in Build mode. The model drafts real JSON operations that are validated by AiPatchValidator and committed atomically, with undo and AI version revert available.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = if (isRunning) "AI is working…" else "Apply as Build",
                onClick = {
                    viewModel.applyLatestPlanAsBuild()
                    viewModel.pushAiStudioView(AiStudioView.PROGRESS)
                },
                enabled = !isRunning && lastUserPrompt != null,
                icon = ChromeIcons.Play,
                fillWidth = true,
                modifier = Modifier.testTag("ai_plan_apply")
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = "Back to chat",
                onClick = { viewModel.pushAiStudioView(AiStudioView.MAIN) },
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Confirmation preferences")
        SettingsCard {
            SettingInfoRow(
                title = "Ask before broad changes",
                value = if (prefs.askBeforeBroadChanges) "On" else "Off",
                valueColor = if (prefs.askBeforeBroadChanges) StudioPalette.Success else StudioPalette.TextMuted
            )
            StudioDivider()
            SettingInfoRow(
                title = "Ask before destructive actions",
                value = if (prefs.askBeforeDestructiveActions) "On" else "Off",
                valueColor = if (prefs.askBeforeDestructiveActions) StudioPalette.Success else StudioPalette.TextMuted
            )
            StudioDivider()
            SettingInfoRow(
                title = "Ask before expensive actions",
                value = if (prefs.askBeforeExpensiveActions) "On" else "Off",
                valueColor = if (prefs.askBeforeExpensiveActions) StudioPalette.Success else StudioPalette.TextMuted
            )
            StudioDivider()
            SettingInfoRow(
                title = "Minimal prompts for small edits",
                value = if (prefs.minimalConfirmSmallEdits) "On" else "Off",
                valueColor = if (prefs.minimalConfirmSmallEdits) StudioPalette.Success else StudioPalette.TextMuted
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "These preferences are saved with AI Agent settings. Build mode currently applies validated drafts directly; use Plan mode above for a review step before applying.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = "Open AI settings",
                onClick = { viewModel.pushAiStudioView(AiStudioView.SETTINGS) },
                icon = ChromeIcons.Gear,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
        }
    }
}

// ==================== LIVE EXECUTION & PROGRESS ====================

@Composable
private fun AiStudioProgressView(viewModel: AppViewModel, originLabel: String, onBack: () -> Unit) {
    val phase by viewModel.aiJobPhase.collectAsStateWithLifecycle()
    val liveSteps by viewModel.liveWorkedSteps.collectAsStateWithLifecycle()
    val messages by viewModel.currentMessages.collectAsStateWithLifecycle()
    val isActive = phase in CONFIRMABLE_PHASES
    val lastAssistant = messages.lastOrNull { !it.isUser }
    val lastUserPrompt = messages.lastOrNull { it.isUser }?.text
    val shownStepList = if (isActive || liveSteps.isNotEmpty()) liveSteps else (lastAssistant?.workedSteps ?: emptyList())
    val shownPhase = if (isActive) phase else (lastAssistant?.phase ?: AiJobPhase.IDLE)
    val progress = aiPhaseProgress(shownPhase)
    val doneCount = shownStepList.count { it.status == WorkedStepStatus.SUCCEEDED }
    val statusText = when {
        isActive -> "Execution in progress"
        shownPhase == AiJobPhase.DONE -> "Completed"
        shownPhase == AiJobPhase.FAILED -> "Failed"
        shownPhase == AiJobPhase.CANCELLED -> "Cancelled"
        else -> "Idle — no run is active"
    }
    val statusColor = when {
        isActive -> StudioPalette.Accent
        shownPhase == AiJobPhase.DONE -> StudioPalette.Success
        shownPhase == AiJobPhase.FAILED -> StudioPalette.Error
        shownPhase == AiJobPhase.CANCELLED -> StudioPalette.Warning
        else -> StudioPalette.TextSecondary
    }

    AiStudioSubScaffold(
        title = "Live Execution & Progress",
        subtitle = "From $originLabel · real step-by-step status",
        onBack = onBack
    ) {
        NoticeBanner("Steps below come from the real AI job: prepare, plan, draft the JSON patch, validate, commit atomically and reload the timeline preview.")
        Spacer(Modifier.height(14.dp))

        SectionHeading("Run status")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(text = "Current phase", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = statusText,
                        style = AppText.Secondary,
                        color = StudioPalette.TextSecondary
                    )
                }
                StudioBadge(text = shownPhase.label, color = statusColor)
            }
            Spacer(Modifier.height(12.dp))
            StudioProgressBar(progress = progress)
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (shownStepList.isEmpty()) {
                    "No steps recorded yet"
                } else {
                    "$doneCount of ${shownStepList.size} steps succeeded"
                },
                style = AppText.Metadata,
                color = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Worked steps")
        if (shownStepList.isEmpty()) {
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Text(text = "Nothing has run yet", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Send a prompt from AI Studio in Build or Plan mode to see each real phase and tool step here.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            }
        } else {
            SettingsCard {
                shownStepList.forEachIndexed { index, step ->
                    if (index > 0) StudioDivider(Modifier.padding(vertical = 4.dp))
                    WorkedStepRow(step)
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (isActive) {
                StudioButton(
                    text = "Cancel run",
                    onClick = { viewModel.cancelAiJob() },
                    style = StudioButtonStyle.Danger,
                    fillWidth = true,
                    modifier = Modifier.weight(1f)
                )
            } else {
                StudioButton(
                    text = "Retry last prompt",
                    onClick = { viewModel.retryLastUserPrompt() },
                    enabled = lastUserPrompt != null,
                    icon = TextIcons.Recent,
                    fillWidth = true,
                    modifier = Modifier.weight(1f)
                )
            }
            StudioButton(
                text = "Open chat",
                onClick = { viewModel.pushAiStudioView(AiStudioView.MAIN) },
                style = StudioButtonStyle.Secondary,
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                isActive -> "Cancel stops the request and leaves the project unchanged."
                lastUserPrompt == null -> "No prompt has been sent yet."
                else -> "Retry re-sends the last prompt to the selected provider."
            },
            style = AppText.Secondary,
            color = StudioPalette.TextMuted,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

// ==================== PROJECT UNDERSTANDING & CONTEXT ====================

@Composable
private fun AiStudioContextView(viewModel: AppViewModel, originLabel: String, onBack: () -> Unit) {
    val project by viewModel.activeProject.collectAsStateWithLifecycle()
    val selectedLayerId by viewModel.selectedLayerId.collectAsStateWithLifecycle()
    val playheadMs by viewModel.playheadMs.collectAsStateWithLifecycle()
    val permissions by viewModel.contextPermissions.collectAsStateWithLifecycle()

    AiStudioSubScaffold(
        title = "Project Understanding & Context",
        subtitle = "From $originLabel · what the assistant can read",
        onBack = onBack
    ) {
        NoticeBanner("This is the local context the assistant can read. When you send a prompt, only the prompt, project structure (if enabled) and selection/playhead (if enabled) are sent to your selected AI provider.")
        Spacer(Modifier.height(14.dp))

        SectionHeading("Current project")
        if (project == null) {
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Text(text = "No project open", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Open or create a project in the Editor to give AI Studio project context.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
                Spacer(Modifier.height(12.dp))
                StudioButton(
                    text = "Return to $originLabel",
                    onClick = { viewModel.closeAiStudio() },
                    icon = ChromeIcons.Back,
                    style = StudioButtonStyle.Secondary,
                    fillWidth = true
                )
            }
        } else {
            val selectedLayer = project?.layers?.firstOrNull { it.id == selectedLayerId }
            SettingsCard {
                SettingInfoRow(title = "Project", value = project?.name ?: "—")
                StudioDivider()
                SettingInfoRow(title = "Canvas", value = "${project?.width ?: 0} × ${project?.height ?: 0} px")
                StudioDivider()
                SettingInfoRow(title = "Frame rate", value = "${project?.fps ?: 0} fps")
                StudioDivider()
                SettingInfoRow(title = "Duration", value = formatAiTimecode(project?.durationMs ?: 0L), mono = true)
                StudioDivider()
                SettingInfoRow(title = "Layers", value = (project?.layers?.size ?: 0).toString())
                StudioDivider()
                SettingInfoRow(title = "Selected layer", value = selectedLayer?.name ?: "None")
                StudioDivider()
                SettingInfoRow(title = "Playhead", value = formatAiTimecode(playheadMs), mono = true)
            }
            if (!project?.layers.isNullOrEmpty()) {
                Spacer(Modifier.height(10.dp))
                SettingsCard {
                    Text(text = "Layer outline", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(6.dp))
                    project?.layers?.take(5)?.forEach { layer ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = layer.name,
                                style = AppText.Body,
                                color = StudioPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            StudioBadge(text = layerTypeLabel(layer.type), color = StudioPalette.TextSecondary)
                        }
                    }
                    val total = project?.layers?.size ?: 0
                    if (total > 5) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "+${total - 5} more layers",
                            style = AppText.Secondary,
                            color = StudioPalette.TextMuted
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Context permissions")
        ContextPermissionsCard(
            permissions = permissions,
            onPermissionsChange = { viewModel.updateContextPermissions(it) }
        )

        Spacer(Modifier.height(14.dp))
        SectionHeading("What would be shared")
        SettingsCard {
            Text(
                text = "Project structure (when enabled) and selection/playhead (when enabled) are included with each prompt you send. Preview frames, media files and attachments are not sent in this version, and nothing is uploaded in the background.",
                style = AppText.Body,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "AI Settings & Capabilities",
                onClick = { viewModel.pushAiStudioView(AiStudioView.SETTINGS) },
                icon = ChromeIcons.Gear,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
        }
    }
}

private fun layerTypeLabel(type: LayerType): String = when (type) {
    LayerType.SHAPE -> "Shape"
    LayerType.TEXT -> "Text"
    LayerType.IMAGE -> "Image"
    LayerType.VIDEO -> "Video"
    LayerType.AUDIO -> "Audio"
    LayerType.GROUP -> "Group"
    LayerType.NULL -> "Null"
    LayerType.CAMERA -> "Camera"
    LayerType.VECTOR -> "Vector"
}

// ==================== GENERATED RESULT & REVIEW ====================

@Composable
private fun AiStudioResultView(viewModel: AppViewModel, originLabel: String, onBack: () -> Unit) {
    val messages by viewModel.currentMessages.collectAsStateWithLifecycle()
    val project by viewModel.activeProject.collectAsStateWithLifecycle()
    val aiPhase by viewModel.aiJobPhase.collectAsStateWithLifecycle()
    val lastResult = messages.lastOrNull { !it.isUser }
    val isRunning = aiPhase in CONFIRMABLE_PHASES
    val history = project?.aiHistory.orEmpty()

    AiStudioSubScaffold(
        title = "Generated Result & Review",
        subtitle = "From $originLabel · inspect changes and versions",
        onBack = onBack
    ) {
        NoticeBanner("Build-mode edits are validated by AiPatchValidator and applied atomically to '${project?.name ?: "the open project"}'. Undo in the Editor or revert an AI version below if a result isn't what you wanted.")
        Spacer(Modifier.height(14.dp))

        SectionHeading("Latest result")
        if (lastResult == null) {
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Text(text = "No generated result yet", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Send a prompt from AI Studio in Build or Plan mode. The assistant's reply, applied changes and step details appear here.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            }
        } else {
            AiChatMessageCard(
                message = lastResult,
                onRetry = if (lastResult.phase == AiJobPhase.FAILED && !isRunning) {
                    { viewModel.retryLastUserPrompt() }
                } else {
                    null
                }
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("AI versions on this project")
        if (history.isEmpty()) {
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp)) {
                Text(text = "No AI versions yet", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Each successful Build edit saves a snapshot of the project before it changed. Revert restores that snapshot.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            }
        } else {
            SettingsCard {
                history.take(6).forEachIndexed { index, entry ->
                    if (index > 0) StudioDivider(Modifier.padding(vertical = 6.dp))
                    Row(verticalAlignment = Alignment.Top) {
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                text = entry.summary.ifBlank { "AI edit" },
                                style = AppText.BodyMedium,
                                color = StudioPalette.TextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "${entry.changeCount} change(s) · ${
                                    SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(entry.timestampMs))
                                }",
                                style = AppText.Secondary,
                                color = StudioPalette.TextMuted
                            )
                            if (entry.prompt.isNotBlank()) {
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "\"${entry.prompt.take(90)}\"",
                                    style = AppText.Secondary,
                                    color = StudioPalette.TextSecondary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        StudioButton(
                            text = "Revert",
                            onClick = { viewModel.revertAiVersion(entry.id) },
                            enabled = !isRunning,
                            style = StudioButtonStyle.Secondary
                        )
                    }
                }
                if (history.size > 6) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "+${history.size - 6} older AI versions stored with the project",
                        style = AppText.Secondary,
                        color = StudioPalette.TextMuted
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Review actions")
        SettingsCard {
            Text(
                text = "Return to the Editor to see the updated canvas and timeline. Revert last AI version restores the snapshot from before the most recent Build edit.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Revert last AI version",
                onClick = { viewModel.revertLastAiVersion() },
                enabled = !isRunning && history.isNotEmpty(),
                icon = ChromeIcons.Undo,
                style = StudioButtonStyle.Secondary,
                fillWidth = true,
                modifier = Modifier.testTag("ai_result_revert")
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = "Return to $originLabel",
                onClick = { viewModel.closeAiStudio() },
                icon = ChromeIcons.Back,
                fillWidth = true
            )
        }
    }
}

// ==================== AI SETTINGS & CAPABILITIES ====================

@Composable
private fun AiStudioSettingsView(viewModel: AppViewModel, originLabel: String, onBack: () -> Unit) {
    val prefs by viewModel.agentPrefs.collectAsStateWithLifecycle()
    val permissions by viewModel.contextPermissions.collectAsStateWithLifecycle()
    val toolPermissions by viewModel.toolPermissions.collectAsStateWithLifecycle()
    val sessions by viewModel.chatSessions.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val selectedProviderId by viewModel.selectedProviderId.collectAsStateWithLifecycle()
    val selectedModelId by viewModel.selectedModelId.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val mcpServers by viewModel.mcpServers.collectAsStateWithLifecycle()

    var tab by remember { mutableIntStateOf(0) }
    var modelPickerOpen by remember { mutableStateOf(false) }
    var modelSearch by remember { mutableStateOf("") }
    var modelPageSize by remember { mutableIntStateOf(40) }
    val provider = providers.firstOrNull { it.id == selectedProviderId } ?: providers.firstOrNull()
    val activeModelId = selectedModelId.ifBlank { provider?.selectedModel.orEmpty() }
    val providerSummary = if (provider == null) {
        "No provider configured"
    } else {
        "${provider.name} · $activeModelId"
    }
    val providerNeedsKey = provider != null &&
        provider.type != BuiltInProviderType.GOOGLE_BUILTIN &&
        !provider.hasApiKey

    AiStudioSubScaffold(
        title = "AI Settings & Capabilities",
        subtitle = "From $originLabel · shared with Settings → AI Agent",
        onBack = onBack
    ) {
        SectionHeading("AI Provider")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = provider?.name ?: "No provider configured",
                        style = AppText.BodyMedium,
                        color = StudioPalette.TextPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = when {
                            provider == null -> "Open Settings → AI Provider to choose a provider"
                            provider.type == BuiltInProviderType.GOOGLE_BUILTIN -> "$activeModelId · Firebase AI Logic (App Check)"
                            provider.hasApiKey -> "$activeModelId · API key saved"
                            else -> "$activeModelId · API key missing"
                        },
                        style = AppText.Secondary,
                        color = if (providerNeedsKey) StudioPalette.Warning else StudioPalette.TextSecondary
                    )
                }
                StudioBadge(
                    text = when {
                        provider == null -> "None"
                        providerNeedsKey -> "Key needed"
                        else -> "Ready"
                    },
                    color = if (providerNeedsKey || provider == null) StudioPalette.Warning else StudioPalette.Success
                )
            }
            if (provider != null && provider.availableModels.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Quick model switch",
                        style = AppText.Label,
                        color = StudioPalette.TextSecondary
                    )
                    StudioButton(
                        text = "Search all ${provider.availableModels.size}",
                        onClick = {
                            modelSearch = ""
                            modelPageSize = 40
                            modelPickerOpen = true
                        },
                        style = StudioButtonStyle.Ghost,
                        modifier = Modifier.testTag("ai_settings_model_search_button")
                    )
                }
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    provider.availableModels.take(24).forEach { model ->
                        StudioChip(
                            text = model.displayName,
                            selected = model.id == activeModelId,
                            onClick = { viewModel.selectProviderAndModelLocal(provider.id, model.id) },
                            modifier = Modifier.testTag("ai_settings_model_${model.id}")
                        )
                    }
                }
                if (provider.availableModels.size > 24) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "${provider.availableModels.size - 24} more models — tap Search all to filter the full list.",
                        style = AppText.Secondary,
                        color = StudioPalette.TextMuted
                    )
                }
                if (modelPickerOpen) {
                    ModelPickerDialog(
                        models = provider.availableModels,
                        currentModelId = activeModelId,
                        search = modelSearch,
                        onSearchChange = {
                            modelSearch = it
                            modelPageSize = 40
                        },
                        pageSize = modelPageSize,
                        onShowMore = { modelPageSize += 40 },
                        onSelect = { model ->
                            modelPickerOpen = false
                            viewModel.selectProviderAndModelLocal(provider.id, model.id)
                        },
                        onDismiss = { modelPickerOpen = false }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Open AI Provider settings",
                onClick = { viewModel.openProviderSettings() },
                icon = AppNavIcons.Provider,
                style = StudioButtonStyle.Secondary,
                fillWidth = true,
                modifier = Modifier.testTag("ai_settings_open_provider")
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Provider, model, API key, endpoint and connection tests live in Settings → AI Provider. Consent, permissions and behaviour below are shared with Settings → AI Agent.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(14.dp))
        StudioSegmentedControl(
            options = listOf("Agent & capabilities", "Skills & MCP"),
            selectedIndex = tab,
            onSelect = { tab = it },
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(14.dp))
        if (tab == 0) {
            AiAgentSettingsPanel(
                prefs = prefs,
                onPrefsChange = { viewModel.updateAgentPrefs(it) },
                permissions = permissions,
                onPermissionsChange = { viewModel.updateContextPermissions(it) },
                toolPermissions = toolPermissions,
                onToggleToolPermission = { viewModel.toggleToolPermission(it) },
                chatSessions = sessions,
                providerSummary = providerSummary
            )
        } else {
            IntegrationsPanel(
                skills = skills,
                onImportSkillUri = { viewModel.importSkillFromUri(it) },
                onImportSkillFromGitHub = { url -> viewModel.importSkillFromGitHub(url) },
                onRemoveSkill = { viewModel.removeSkill(it) },
                mcpServers = mcpServers,
                onAddMcpServer = { name, url, transport, authHeader ->
                    viewModel.addAndTestMcpServer(name, url, transport, authHeader)
                },
                onRemoveMcpServer = { viewModel.removeMcpServer(it) },
                onNotice = { viewModel.showToast(it) }
            )
        }
    }
}

private fun formatAiTimecode(ms: Long): String {
    val safe = ms.coerceAtLeast(0L)
    val minutes = safe / 60000L
    val seconds = (safe / 1000L) % 60L
    val hundredths = (safe % 1000L) / 10L
    return "%02d:%02d.%02d".format(minutes, seconds, hundredths)
}
