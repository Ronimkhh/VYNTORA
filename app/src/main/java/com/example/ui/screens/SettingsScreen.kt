package com.example.ui.screens

import android.Manifest
import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.Settings
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.BuildConfig
import com.example.R
import com.example.model.AnimationSpeed
import com.example.model.BuiltInProviderType
import com.example.model.SettingsRoute
import com.example.ui.components.StudioBadge
import com.example.ui.components.StudioButton
import com.example.ui.components.StudioButtonStyle
import com.example.ui.components.StudioCard
import com.example.ui.components.StudioChip
import com.example.ui.components.StudioDialog
import com.example.ui.components.StudioDivider
import com.example.ui.components.StudioDropdownMenu
import com.example.ui.components.StudioIconButton
import com.example.ui.components.StudioMenuItem
import com.example.ui.components.StudioProgressBar
import com.example.ui.components.StudioSegmentedControl
import com.example.ui.components.StudioTextField
import com.example.ui.components.StudioTopBar
import com.example.ui.components.studioClickable
import com.example.ui.icons.AppNavIcons
import com.example.ui.icons.ChromeIcons
import com.example.ui.icons.EffectIcons
import com.example.ui.icons.TextIcons
import com.example.ui.theme.AppText
import com.example.ui.theme.StudioPalette
import com.example.viewmodel.AppViewModel
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val QUALITY_OPTIONS = listOf("Auto", "720p", "540p")
private val ASPECT_OPTIONS = listOf("9:16", "16:9", "1:1", "4:5", "4:3")
private val FPS_OPTIONS = listOf(24, 25, 30, 60)
private val AUTOSAVE_OPTIONS = listOf(5, 15, 30, 60)
private const val CACHE_QUOTA_BYTES = 256L * 1024L * 1024L

/**
 * Global Settings destination (single-shell). The category list opens focused sub-screens while
 * the shell keeps the bottom navigation visible with Settings active. Non-AI preferences are
 * local/session state; AI Provider and MCP & Skills make network requests only when the user
 * explicitly taps Test connection, Fetch models, Fetch from GitHub or Save & test connection.
 */
@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    onOpenInfo: (InfoPage) -> Unit
) {
    val stack by viewModel.settingsStack.collectAsStateWithLifecycle()
    val route = stack.lastOrNull() ?: SettingsRoute.HOME

    val animationSpeed by viewModel.animationSpeed.collectAsStateWithLifecycle()
    val reduceMotion by viewModel.reduceMotion.collectAsStateWithLifecycle()
    val editorPrefs by viewModel.editorPrefs.collectAsStateWithLifecycle()
    val performancePrefs by viewModel.performancePrefs.collectAsStateWithLifecycle()
    val agentPrefs by viewModel.agentPrefs.collectAsStateWithLifecycle()
    val contextPermissions by viewModel.contextPermissions.collectAsStateWithLifecycle()
    val providers by viewModel.providers.collectAsStateWithLifecycle()
    val selectedProviderId by viewModel.selectedProviderId.collectAsStateWithLifecycle()
    val selectedModelId by viewModel.selectedModelId.collectAsStateWithLifecycle()
    val toolPermissions by viewModel.toolPermissions.collectAsStateWithLifecycle()
    val chatSessions by viewModel.chatSessions.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val mcpServers by viewModel.mcpServers.collectAsStateWithLifecycle()

    val onBack: () -> Unit = { viewModel.closeSettings() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(StudioPalette.MainBg)
            .statusBarsPadding()
            .imePadding()
            .testTag("settings_screen")
    ) {
        when (route) {
            SettingsRoute.HOME -> SettingsHome(
                onBack = onBack,
                onOpen = { viewModel.openSettingsRoute(it) }
            )

            SettingsRoute.APPEARANCE -> SettingsSubScaffold(title = "Appearance", onBack = onBack) {
                NoticeBanner("Studio Dark is the fixed theme for AI Motion. Light and alternate themes aren't included.")
                Spacer(Modifier.height(14.dp))

                SectionHeading("Theme")
                SettingsCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(text = "Studio Dark", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = "Fixed dark palette shared with the Editor.",
                                style = AppText.Secondary,
                                color = StudioPalette.TextSecondary
                            )
                        }
                        Spacer(Modifier.width(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                            listOf(
                                StudioPalette.MainBg,
                                StudioPalette.CardPanel,
                                StudioPalette.Accent,
                                StudioPalette.Success,
                                StudioPalette.Warning,
                                StudioPalette.Error
                            ).forEach { swatch ->
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(swatch)
                                        .border(1.dp, StudioPalette.Border, RoundedCornerShape(4.dp))
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
                SectionHeading("Motion")
                SettingsCard {
                    SettingToggleRow(
                        title = "Reduce motion",
                        subtitle = "Shortens or removes panel and page transitions. Session-only preview.",
                        checked = reduceMotion,
                        onCheckedChange = { viewModel.setReduceMotion(it) }
                    )
                    StudioDivider()
                    Spacer(Modifier.height(10.dp))
                    Text(text = "Motion speed", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Controls UI transitions and animation timing. Current: ${animationSpeed.label.lowercase()}.",
                        style = AppText.Secondary,
                        color = StudioPalette.TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    val speeds = remember { listOf(AnimationSpeed.SLOW, AnimationSpeed.NORMAL, AnimationSpeed.FAST) }
                    StudioSegmentedControl(
                        options = speeds.map { it.label },
                        selectedIndex = speeds.indexOf(animationSpeed).coerceAtLeast(0),
                        onSelect = { index -> speeds.getOrNull(index)?.let { viewModel.setAnimationSpeed(it) } },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                Spacer(Modifier.height(14.dp))
                SectionHeading("Timeline density")
                SettingsCard {
                    SettingToggleRow(
                        title = "Compact timeline rows",
                        subtitle = "Tighter rows in the timeline. Session-only placeholder — the timeline doesn't read this yet.",
                        checked = editorPrefs.compactTimelineRows,
                        onCheckedChange = {
                            viewModel.updateEditorPrefs(editorPrefs.copy(compactTimelineRows = it))
                        }
                    )
                }
            }

            SettingsRoute.AI_PROVIDER -> SettingsAiProvider(
                viewModel = viewModel,
                providers = providers,
                selectedProviderId = selectedProviderId,
                selectedModelId = selectedModelId,
                onBack = onBack
            )

            SettingsRoute.AI_AGENT -> {
                val provider = providers.firstOrNull { it.id == selectedProviderId } ?: providers.firstOrNull()
                val providerSummary = if (provider == null) {
                    "No provider configured"
                } else {
                    "${provider.name} · ${selectedModelId.ifBlank { provider.selectedModel }}"
                }
                SettingsSubScaffold(title = "AI Agent", onBack = onBack) {
                    Text(
                        text = "Shared with AI Studio → AI Settings & Capabilities",
                        style = AppText.Secondary,
                        color = StudioPalette.TextMuted
                    )
                    Spacer(Modifier.height(10.dp))
                    AiAgentSettingsPanel(
                        prefs = agentPrefs,
                        onPrefsChange = { viewModel.updateAgentPrefs(it) },
                        permissions = contextPermissions,
                        onPermissionsChange = { viewModel.updateContextPermissions(it) },
                        toolPermissions = toolPermissions,
                        onToggleToolPermission = { viewModel.toggleToolPermission(it) },
                        chatSessions = chatSessions,
                        providerSummary = providerSummary
                    )
                }
            }

            SettingsRoute.EDITOR -> SettingsSubScaffold(title = "Editor", onBack = onBack) {
                NoticeBanner("Editor defaults are session-only placeholders in this build. The New project sheet still asks for aspect ratio and frame rate each time.")
                Spacer(Modifier.height(14.dp))

                SectionHeading("New project defaults")
                SettingsCard {
                    Text(text = "Default aspect ratio", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ASPECT_OPTIONS.forEach { ratio ->
                            StudioChip(
                                text = ratio,
                                selected = editorPrefs.defaultAspect == ratio,
                                onClick = { viewModel.updateEditorPrefs(editorPrefs.copy(defaultAspect = ratio)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(text = "Default frame rate", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FPS_OPTIONS.forEach { fps ->
                            StudioChip(
                                text = "$fps fps",
                                selected = editorPrefs.defaultFps == fps,
                                onClick = { viewModel.updateEditorPrefs(editorPrefs.copy(defaultFps = fps)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    StudioDivider()
                    SettingToggleRow(
                        title = "Snapping by default",
                        subtitle = "Start new editing sessions with snapping enabled.",
                        checked = editorPrefs.snappingDefault,
                        onCheckedChange = { viewModel.updateEditorPrefs(editorPrefs.copy(snappingDefault = it)) }
                    )
                }

                Spacer(Modifier.height(14.dp))
                SectionHeading("Timeline & saving")
                SettingsCard {
                    Text(text = "Autosave interval", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "The editor saves after every edit today. This interval is a placeholder for a future autosave scheduler.",
                        style = AppText.Secondary,
                        color = StudioPalette.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AUTOSAVE_OPTIONS.forEach { sec ->
                            StudioChip(
                                text = "${sec}s",
                                selected = editorPrefs.autosaveIntervalSec == sec,
                                onClick = { viewModel.updateEditorPrefs(editorPrefs.copy(autosaveIntervalSec = sec)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    StudioDivider()
                    Spacer(Modifier.height(10.dp))
                    Text(text = "Timeline row density", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(8.dp))
                    StudioSegmentedControl(
                        options = listOf("Comfortable", "Compact"),
                        selectedIndex = if (editorPrefs.compactTimelineRows) 1 else 0,
                        onSelect = { viewModel.updateEditorPrefs(editorPrefs.copy(compactTimelineRows = it == 1)) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Placeholder — the timeline layout isn't changed in this build.",
                        style = AppText.Secondary,
                        color = StudioPalette.TextMuted
                    )
                }

                Spacer(Modifier.height(14.dp))
                SectionHeading("Preview")
                SettingsCard {
                    Text(
                        text = "Default preview quality for new projects",
                        style = AppText.BodyMedium,
                        color = StudioPalette.TextPrimary
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Playback preview quality for this device is set in Storage & Performance.",
                        style = AppText.Secondary,
                        color = StudioPalette.TextSecondary
                    )
                    Spacer(Modifier.height(8.dp))
                    StudioSegmentedControl(
                        options = QUALITY_OPTIONS,
                        selectedIndex = QUALITY_OPTIONS.indexOf(editorPrefs.previewQuality).coerceAtLeast(0),
                        onSelect = { index ->
                            viewModel.updateEditorPrefs(editorPrefs.copy(previewQuality = QUALITY_OPTIONS[index]))
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            SettingsRoute.STORAGE -> SettingsStorage(
                viewModel = viewModel,
                previewQuality = performancePrefs.previewQuality,
                proxyQuality = performancePrefs.proxyQuality,
                onBack = onBack
            )

            SettingsRoute.PRIVACY -> SettingsPrivacy(
                viewModel = viewModel,
                cloudConsent = agentPrefs.cloudProcessingConsent,
                onBack = onBack
            )

            SettingsRoute.CAPABILITIES -> SettingsCapabilities(onBack = onBack)

            SettingsRoute.INTEGRATIONS -> SettingsSubScaffold(title = "MCP & Skills", onBack = onBack) {
                NoticeBanner("Skills are stored on this device and included in AI prompts (up to 4). GitHub skill import and MCP connection tests use the network and report real results. Live MCP tool calls aren't executed by the agent yet.")
                Spacer(Modifier.height(14.dp))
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

            SettingsRoute.ABOUT -> SettingsAbout(onBack = onBack, onOpenInfo = onOpenInfo)
        }
    }
}

// ==================== CATEGORY LIST ====================

@Composable
private fun ColumnScope.SettingsHome(
    onBack: () -> Unit,
    onOpen: (SettingsRoute) -> Unit
) {
    StudioTopBar(title = "Settings", onBack = onBack)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        Text(
            text = "AI Motion ${BuildConfig.VERSION_NAME} · Studio Dark",
            style = AppText.Metadata,
            color = StudioPalette.TextMuted,
            modifier = Modifier.padding(start = 2.dp, bottom = 10.dp)
        )

        SettingActionRow(
            icon = AppNavIcons.Appearance,
            title = "Appearance",
            subtitle = "Theme, motion and timeline density",
            onClick = { onOpen(SettingsRoute.APPEARANCE) },
            modifier = Modifier.testTag("settings_row_appearance")
        )
        Spacer(Modifier.height(8.dp))
        SettingActionRow(
            icon = AppNavIcons.Provider,
            title = "AI Provider",
            subtitle = "Provider, model, API key and endpoint",
            onClick = { onOpen(SettingsRoute.AI_PROVIDER) },
            modifier = Modifier.testTag("settings_row_ai_provider")
        )
        Spacer(Modifier.height(8.dp))
        SettingActionRow(
            icon = AppNavIcons.AiStudio,
            title = "AI Agent",
            subtitle = "Behaviour, permissions and capabilities",
            onClick = { onOpen(SettingsRoute.AI_AGENT) },
            modifier = Modifier.testTag("settings_row_ai_agent")
        )
        Spacer(Modifier.height(8.dp))
        SettingActionRow(
            icon = AppNavIcons.Editor,
            title = "Editor",
            subtitle = "Aspect ratio, frame rate and snapping defaults",
            onClick = { onOpen(SettingsRoute.EDITOR) },
            modifier = Modifier.testTag("settings_row_editor")
        )
        Spacer(Modifier.height(8.dp))
        SettingActionRow(
            icon = AppNavIcons.Storage,
            title = "Storage & Performance",
            subtitle = "Preview quality, cache and device capability",
            onClick = { onOpen(SettingsRoute.STORAGE) },
            modifier = Modifier.testTag("settings_row_storage")
        )
        Spacer(Modifier.height(8.dp))
        SettingActionRow(
            icon = AppNavIcons.Privacy,
            title = "Privacy & Permissions",
            subtitle = "Media access, cloud consent and data summary",
            onClick = { onOpen(SettingsRoute.PRIVACY) },
            modifier = Modifier.testTag("settings_row_privacy")
        )
        Spacer(Modifier.height(8.dp))
        SettingActionRow(
            icon = AppNavIcons.Capabilities,
            title = "Capabilities",
            subtitle = "Device info, supported features and coming soon",
            onClick = { onOpen(SettingsRoute.CAPABILITIES) },
            modifier = Modifier.testTag("settings_row_capabilities")
        )
        Spacer(Modifier.height(8.dp))
        SettingActionRow(
            icon = AppNavIcons.Integrations,
            title = "MCP & Skills",
            subtitle = "External tools and reusable instructions",
            onClick = { onOpen(SettingsRoute.INTEGRATIONS) },
            modifier = Modifier.testTag("settings_row_integrations")
        )
        Spacer(Modifier.height(8.dp))
        SettingActionRow(
            icon = AppNavIcons.About,
            title = "About",
            subtitle = "Version, licences and links",
            onClick = { onOpen(SettingsRoute.ABOUT) },
            modifier = Modifier.testTag("settings_row_about")
        )

        Spacer(Modifier.height(16.dp))
        NoticeBanner("Settings marked as preview are stored for this session only. Network requests are made only when you tap Test connection, Fetch models, Fetch from GitHub or Save & test connection.")
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ColumnScope.SettingsSubScaffold(
    title: String,
    onBack: () -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    StudioTopBar(title = title, onBack = onBack)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp)
    ) {
        content()
        Spacer(Modifier.height(28.dp))
    }
}

// ==================== AI PROVIDER ====================

@Composable
private fun ColumnScope.SettingsAiProvider(
    viewModel: AppViewModel,
    providers: List<com.example.model.AiProviderConfig>,
    selectedProviderId: String,
    selectedModelId: String,
    onBack: () -> Unit
) {
    val provider = providers.firstOrNull { it.id == selectedProviderId } ?: providers.firstOrNull()

    SettingsSubScaffold(title = "AI Provider", onBack = onBack) {
        NoticeBanner("Provider and model settings are shared with AI Studio. Test connection and Fetch models make real network requests to the selected provider; keys and endpoints are saved on this device.")
        Spacer(Modifier.height(14.dp))

        if (provider == null) {
            StudioCard(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                Text(text = "No provider configured", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Provider configuration isn't available in this build.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
            }
            return@SettingsSubScaffold
        }

        val scope = rememberCoroutineScope()
        var providerMenuOpen by remember(provider.id) { mutableStateOf(false) }
        var modelMenuOpen by remember(provider.id) { mutableStateOf(false) }
        var modelSearch by remember(provider.id) { mutableStateOf("") }
        var modelPageSize by remember(provider.id) { mutableIntStateOf(40) }
        var apiKeyInput by remember(provider.id) { mutableStateOf("") }
        var showApiKey by remember(provider.id) { mutableStateOf(false) }
        var endpointInput by remember(provider.id, provider.baseUrl) { mutableStateOf(provider.baseUrl) }
        var exactModelInput by remember(provider.id, selectedModelId) { mutableStateOf(selectedModelId) }
        var testLoading by remember(provider.id) { mutableStateOf(false) }
        var testOk by remember(provider.id) { mutableStateOf<Boolean?>(null) }
        var testMessage by remember(provider.id) { mutableStateOf<String?>(null) }
        var fetchLoading by remember(provider.id) { mutableStateOf(false) }
        var fetchFailed by remember(provider.id) { mutableStateOf(false) }
        var fetchMessage by remember(provider.id) { mutableStateOf<String?>(null) }

        val currentModelId = selectedModelId.ifBlank { provider.selectedModel }
        val currentModel = provider.availableModels.firstOrNull { it.id == currentModelId }
        val effectiveBaseUrl = endpointInput.trim().ifBlank { provider.baseUrl }

        SectionHeading("Provider & model")
        SettingsCard {
            Text(text = "Provider", style = AppText.Label, color = StudioPalette.TextSecondary)
            Spacer(Modifier.height(6.dp))
            Box {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(StudioPalette.InputBg)
                        .border(1.dp, StudioPalette.Border, RoundedCornerShape(10.dp))
                        .studioClickable { providerMenuOpen = true }
                        .padding(horizontal = 12.dp, vertical = 11.dp)
                        .testTag("ai_provider_dropdown"),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(text = provider.name, style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                        Text(
                            text = provider.type.displayName,
                            style = AppText.Secondary,
                            color = StudioPalette.TextMuted
                        )
                    }
                    Icon(
                        imageVector = ChromeIcons.ChevronDown,
                        contentDescription = null,
                        tint = StudioPalette.TextSecondary,
                        modifier = Modifier.size(18.dp)
                    )
                }
                StudioDropdownMenu(
                    expanded = providerMenuOpen,
                    onDismissRequest = { providerMenuOpen = false },
                    items = providers.map { option ->
                        StudioMenuItem(
                            label = option.name,
                            icon = if (option.id == provider.id) TextIcons.Tick else null,
                            tint = if (option.id == provider.id) StudioPalette.Accent else StudioPalette.TextPrimary,
                            onClick = {
                                providerMenuOpen = false
                                val model = option.selectedModel.ifBlank {
                                    option.availableModels.firstOrNull()?.id.orEmpty()
                                }
                                if (model.isNotBlank()) {
                                    viewModel.selectProviderAndModelLocal(option.id, model)
                                }
                            }
                        )
                    }
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = "OpenAI-compatible endpoints can be used with the OpenAI provider by entering a custom endpoint and exact model ID.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )

            Spacer(Modifier.height(14.dp))
            Text(text = "Model", style = AppText.Label, color = StudioPalette.TextSecondary)
            Spacer(Modifier.height(6.dp))
            if (provider.availableModels.isNotEmpty()) {
                Box {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(StudioPalette.InputBg)
                            .border(1.dp, StudioPalette.Border, RoundedCornerShape(10.dp))
                            .studioClickable {
                                modelSearch = ""
                                modelPageSize = 40
                                modelMenuOpen = true
                            }
                            .padding(horizontal = 12.dp, vertical = 11.dp)
                            .testTag("ai_model_dropdown"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = currentModel?.displayName ?: currentModelId.ifBlank { "No model selected" },
                                style = AppText.BodyMedium,
                                color = StudioPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = currentModelId.ifBlank { "—" },
                                style = AppText.Timecode,
                                color = StudioPalette.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = ChromeIcons.ChevronDown,
                            contentDescription = null,
                            tint = StudioPalette.TextSecondary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                Text(
                    text = "No model list is stored for this provider yet. Enter the exact model ID below or tap Fetch models.",
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary
                )
            }

            if (modelMenuOpen) {
                ModelPickerDialog(
                    models = provider.availableModels,
                    currentModelId = currentModelId,
                    search = modelSearch,
                    onSearchChange = {
                        modelSearch = it
                        modelPageSize = 40
                    },
                    pageSize = modelPageSize,
                    onShowMore = { modelPageSize += 40 },
                    onSelect = { model ->
                        modelMenuOpen = false
                        viewModel.selectProviderAndModelLocal(provider.id, model.id)
                    },
                    onDismiss = { modelMenuOpen = false }
                )
            }

            Spacer(Modifier.height(12.dp))
            StudioTextField(
                value = exactModelInput,
                onValueChange = { exactModelInput = it },
                label = "Exact model ID",
                placeholder = "e.g. gpt-4.1",
                singleLine = true,
                modifier = Modifier.testTag("ai_provider_exact_model")
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = "Use this model ID",
                onClick = {
                    val id = exactModelInput.trim()
                    if (id.isNotEmpty()) {
                        viewModel.selectProviderAndModelLocal(provider.id, id)
                        viewModel.showToast("Model set to $id")
                    }
                },
                enabled = exactModelInput.isNotBlank() && exactModelInput.trim() != currentModelId,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = if (fetchLoading) "Fetching models…" else "Fetch models from provider",
                onClick = {
                    if (!fetchLoading) {
                        fetchLoading = true
                        fetchFailed = false
                        fetchMessage = null
                        scope.launch {
                            val res = viewModel.fetchProviderModels(
                                type = provider.type,
                                name = provider.name,
                                baseUrl = effectiveBaseUrl,
                                apiKey = apiKeyInput,
                                existingId = provider.id
                            )
                            fetchLoading = false
                            res.onSuccess { models ->
                                fetchFailed = false
                                fetchMessage = "Fetched ${models.size} model(s) from ${provider.name}."
                                viewModel.showToast("Fetched ${models.size} models")
                            }.onFailure { err ->
                                fetchFailed = true
                                fetchMessage = err.localizedMessage ?: "Could not fetch models."
                            }
                        }
                    }
                },
                enabled = !fetchLoading,
                icon = TextIcons.Recent,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
            if (fetchMessage != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    text = fetchMessage.orEmpty(),
                    style = AppText.Secondary,
                    color = if (fetchFailed) StudioPalette.Error else StudioPalette.Success,
                    modifier = Modifier.testTag("ai_provider_fetch_notice")
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (provider.type == BuiltInProviderType.GOOGLE_BUILTIN) {
                    "Built-in Gemini uses the fixed model list bundled with Firebase AI Logic."
                } else {
                    "Fetches the real model list from ${provider.baseUrl}/models using the saved or currently entered API key."
                },
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Authentication")
        SettingsCard {
            if (provider.type == BuiltInProviderType.GOOGLE_BUILTIN) {
                Text(
                    text = "Built-in Gemini uses Firebase AI Logic with App Check instead of an API key. No key entry is needed for this provider.",
                    style = AppText.Body,
                    color = StudioPalette.TextSecondary
                )
                Spacer(Modifier.height(6.dp))
                NoticeBanner(
                    text = "Firebase AI Logic verifies this app with App Check. Debug builds need a registered App Check debug token; if Test connection reports an App Check or empty-reply error, choose Google (API Key), OpenAI or Claude and enter an API key instead.",
                    tone = StudioPalette.Warning
                )
            } else {
                Text(text = "API key", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (provider.hasApiKey) {
                        "A key is stored on this device (${provider.maskedKey.ifBlank { "••••••••" }})."
                    } else {
                        "No API key stored for this provider."
                    },
                    style = AppText.Secondary,
                    color = StudioPalette.TextSecondary
                )
                Spacer(Modifier.height(8.dp))
                StudioTextField(
                    value = apiKeyInput,
                    onValueChange = {
                        apiKeyInput = it
                        testOk = null
                        testMessage = null
                    },
                    placeholder = if (provider.hasApiKey) "Enter a new key to replace" else "Paste API key",
                    singleLine = true,
                    visualTransformation = if (showApiKey) VisualTransformation.None else PasswordVisualTransformation(),
                    trailing = {
                        StudioIconButton(
                            icon = if (showApiKey) EffectIcons.EyeOff else EffectIcons.Eye,
                            contentDescription = if (showApiKey) "Hide API key" else "Show API key",
                            onClick = { showApiKey = !showApiKey },
                            size = 30.dp,
                            iconSize = 16.dp,
                            modifier = Modifier.testTag("ai_provider_key_toggle")
                        )
                    },
                    modifier = Modifier.testTag("ai_provider_key_field")
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StudioButton(
                        text = "Save API key",
                        onClick = {
                            viewModel.saveProviderKeyLocal(provider.id, apiKeyInput)
                            apiKeyInput = ""
                            showApiKey = false
                        },
                        enabled = apiKeyInput.isNotBlank(),
                        fillWidth = true,
                        modifier = Modifier.weight(1f)
                    )
                    if (provider.hasApiKey) {
                        StudioButton(
                            text = "Clear key",
                            onClick = {
                                viewModel.saveProviderKeyLocal(provider.id, "")
                                testOk = null
                                testMessage = null
                            },
                            style = StudioButtonStyle.Ghost,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Keys are stored only in this device's encrypted vault and are sent only to this provider's endpoint when you test or run AI.",
                    style = AppText.Secondary,
                    color = StudioPalette.TextMuted
                )
            }

            Spacer(Modifier.height(12.dp))
            StudioDivider()
            Spacer(Modifier.height(12.dp))
            StudioTextField(
                value = endpointInput,
                onValueChange = {
                    endpointInput = it
                    testOk = null
                    testMessage = null
                },
                label = "Custom endpoint (optional)",
                placeholder = "https://api.example.com/v1",
                singleLine = true,
                enabled = provider.type != BuiltInProviderType.GOOGLE_BUILTIN,
                modifier = Modifier.testTag("ai_provider_endpoint_field")
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = "Save endpoint",
                onClick = {
                    viewModel.saveProviderEndpointLocal(provider.id, endpointInput)
                    testOk = null
                    testMessage = null
                },
                enabled = provider.type != BuiltInProviderType.GOOGLE_BUILTIN && endpointInput.trim() != provider.baseUrl.trim(),
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (provider.type == BuiltInProviderType.GOOGLE_BUILTIN) {
                    "The built-in provider endpoint is managed by Firebase AI Logic."
                } else {
                    "Used for connection tests, model fetching and AI requests. Save changes before leaving this screen."
                },
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Connection status")
        SettingsCard {
            val statusLabel = when {
                testLoading -> "Testing…"
                testOk == true -> "Connected"
                testOk == false -> "Failed"
                else -> "Not tested"
            }
            val statusColor = when {
                testLoading -> StudioPalette.Accent
                testOk == true -> StudioPalette.Success
                testOk == false -> StudioPalette.Error
                else -> StudioPalette.TextSecondary
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(text = "Status", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = testMessage ?: "No connection test has been run for this provider yet.",
                        style = AppText.Secondary,
                        color = if (testOk == false) StudioPalette.Error else StudioPalette.TextSecondary
                    )
                }
                StudioBadge(text = statusLabel, color = statusColor)
            }
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = if (testLoading) "Testing connection…" else "Test connection",
                onClick = {
                    if (!testLoading) {
                        testLoading = true
                        testOk = null
                        testMessage = null
                        scope.launch {
                            val res = viewModel.testProviderConnection(
                                type = provider.type,
                                baseUrl = effectiveBaseUrl,
                                apiKey = apiKeyInput,
                                existingId = provider.id
                            )
                            testLoading = false
                            res.onSuccess { msg ->
                                testOk = true
                                testMessage = msg
                                viewModel.showToast("Connection OK")
                            }.onFailure { err ->
                                testOk = false
                                testMessage = err.localizedMessage ?: "Connection failed"
                                viewModel.showToast("Connection failed")
                            }
                        }
                    }
                },
                enabled = !testLoading,
                icon = AppNavIcons.Cloud,
                style = StudioButtonStyle.Secondary,
                fillWidth = true,
                modifier = Modifier.testTag("ai_provider_test_button")
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Test connection performs a real check: a minimal Gemini generation for the built-in provider, or a GET to the provider's /models endpoint for API-key providers.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(14.dp))
        NoticeBanner("Provider, model, key and endpoint changes apply to AI Studio immediately. Built-in Gemini additionally requires App Check verification for this app.")
    }
}

/** Case-insensitive model search across model ID, display name and provider name. */
fun filterProviderModels(
    models: List<com.example.model.ModelInfo>,
    search: String
): List<com.example.model.ModelInfo> {
    val query = search.trim().lowercase()
    if (query.isEmpty()) return models
    return models.filter { model ->
        model.id.lowercase().contains(query) ||
            model.displayName.lowercase().contains(query) ||
            model.providerName.lowercase().contains(query)
    }
}

/**
 * Searchable, paginated model picker over the provider's real fetched/bundled model list.
 * A page is shown at a time (40 rows) so providers returning hundreds of models stay fast.
 */
@Composable
fun ModelPickerDialog(
    models: List<com.example.model.ModelInfo>,
    currentModelId: String,
    search: String,
    onSearchChange: (String) -> Unit,
    pageSize: Int,
    onShowMore: () -> Unit,
    onSelect: (com.example.model.ModelInfo) -> Unit,
    onDismiss: () -> Unit
) {
    val filtered = remember(models, search) { filterProviderModels(models, search) }
    val visible = filtered.take(pageSize.coerceAtLeast(1))
    val hasMore = visible.size < filtered.size

    StudioDialog(
        onDismissRequest = onDismiss,
        title = "Choose model",
        confirmText = "Close",
        onConfirm = onDismiss
    ) {
        StudioTextField(
            value = search,
            onValueChange = onSearchChange,
            placeholder = "Search ${models.size} models by name or ID",
            singleLine = true,
            leadingIcon = TextIcons.Search,
            trailing = {
                if (search.isNotEmpty()) {
                    StudioIconButton(
                        icon = ChromeIcons.Close,
                        contentDescription = "Clear model search",
                        onClick = { onSearchChange("") },
                        size = 28.dp,
                        iconSize = 14.dp
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("ai_model_search")
        )
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${filtered.size} of ${models.size} models",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
            if (search.isNotBlank()) {
                Text(
                    text = "Filtered",
                    style = AppText.Metadata,
                    color = StudioPalette.Accent
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        if (filtered.isEmpty()) {
            Text(
                text = "No models match \"$search\".",
                style = AppText.Body,
                color = StudioPalette.TextSecondary,
                modifier = Modifier.padding(vertical = 18.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .testTag("ai_model_picker_list"),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(visible, key = { it.id }) { model ->
                    val selected = model.id == currentModelId
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(9.dp))
                            .background(if (selected) StudioPalette.AccentSubtleBg else StudioPalette.CardPanel)
                            .border(
                                1.dp,
                                if (selected) StudioPalette.Accent else StudioPalette.Divider,
                                RoundedCornerShape(9.dp)
                            )
                            .studioClickable { onSelect(model) }
                            .padding(horizontal = 10.dp, vertical = 9.dp)
                            .testTag("ai_model_item_${model.id}"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = model.displayName,
                                style = AppText.BodyMedium,
                                color = if (selected) StudioPalette.Accent else StudioPalette.TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = model.id,
                                style = AppText.Timecode,
                                color = StudioPalette.TextMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = TextIcons.Tick,
                                contentDescription = "Selected model",
                                tint = StudioPalette.Accent,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (hasMore) {
                    item(key = "__model_picker_more__") {
                        StudioButton(
                            text = "Show more (${filtered.size - visible.size} remaining)",
                            onClick = onShowMore,
                            style = StudioButtonStyle.Secondary,
                            fillWidth = true,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .testTag("ai_model_picker_more")
                        )
                    }
                }
            }
        }
    }
}

// ==================== STORAGE & PERFORMANCE ====================

@Composable
private fun ColumnScope.SettingsStorage(
    viewModel: AppViewModel,
    previewQuality: String,
    proxyQuality: String,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    var cacheTick by remember { mutableIntStateOf(0) }
    var showClearDialog by remember { mutableStateOf(false) }
    val cacheBytes by produceState<Long?>(initialValue = null, key1 = cacheTick) {
        value = withContext(Dispatchers.IO) { dirSizeBytes(context.cacheDir) }
    }
    val storageInfo = remember { readStorageInfo(context) }
    val deviceInfo = remember { readDeviceInfo(context) }

    SettingsSubScaffold(title = "Storage & Performance", onBack = onBack) {
        NoticeBanner("Clearing cache removes temporary preview and export scratch files only. Projects are never deleted from this screen.")
        Spacer(Modifier.height(14.dp))

        SectionHeading("Playback quality")
        SettingsCard {
            Text(text = "Preview quality", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Auto picks 720p on devices with 4 GB RAM or more and 540p on lower-memory devices. Session-only placeholder.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            StudioSegmentedControl(
                options = QUALITY_OPTIONS,
                selectedIndex = QUALITY_OPTIONS.indexOf(previewQuality).coerceAtLeast(0),
                onSelect = { index ->
                    viewModel.updatePerformancePrefs(
                        viewModel.performancePrefs.value.copy(previewQuality = QUALITY_OPTIONS[index])
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(14.dp))
            StudioDivider()
            Spacer(Modifier.height(10.dp))
            Text(text = "Proxy quality", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(2.dp))
            Text(
                text = "Used for heavy media previews once proxy generation is connected. Session-only placeholder.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(8.dp))
            StudioSegmentedControl(
                options = QUALITY_OPTIONS,
                selectedIndex = QUALITY_OPTIONS.indexOf(proxyQuality).coerceAtLeast(0),
                onSelect = { index ->
                    viewModel.updatePerformancePrefs(
                        viewModel.performancePrefs.value.copy(proxyQuality = QUALITY_OPTIONS[index])
                    )
                },
                modifier = Modifier.fillMaxWidth()
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Cache")
        SettingsCard {
            SettingInfoRow(title = "Cache used", value = cacheBytes?.let { formatBytes(it) } ?: "Calculating…")
            StudioDivider()
            SettingInfoRow(title = "Cache quota", value = formatBytes(CACHE_QUOTA_BYTES))
            Spacer(Modifier.height(8.dp))
            StudioProgressBar(
                progress = ((cacheBytes ?: 0L).toFloat() / CACHE_QUOTA_BYTES.toFloat()).coerceIn(0f, 1f)
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Clear cache",
                onClick = { showClearDialog = true },
                enabled = (cacheBytes ?: 0L) > 0L,
                icon = ChromeIcons.Trash,
                style = StudioButtonStyle.Secondary,
                fillWidth = true,
                modifier = Modifier.testTag("settings_clear_cache")
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Storage")
        SettingsCard {
            SettingInfoRow(title = "Available storage", value = formatBytes(storageInfo.first))
            StudioDivider()
            SettingInfoRow(title = "Total internal storage", value = formatBytes(storageInfo.second))
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Device capability")
        SettingsCard {
            SettingInfoRow(title = "Android version", value = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            StudioDivider()
            SettingInfoRow(title = "RAM", value = formatRam(deviceInfo.totalRamBytes))
            StudioDivider()
            SettingInfoRow(title = "GPU / GLES tier", value = deviceInfo.glesVersion)
            StudioDivider()
            SettingInfoRow(title = "CPU cores", value = deviceInfo.cpuCores.toString())
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Read-only summary. Device capability detection is informational in this build.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }
    }

    if (showClearDialog) {
        StudioDialog(
            onDismissRequest = { showClearDialog = false },
            title = "Clear cache?",
            dismissText = "Cancel",
            confirmText = "Clear",
            destructive = true,
            onConfirm = {
                clearCacheDir(context)
                showClearDialog = false
                cacheTick++
                viewModel.showToast("Cache cleared")
            }
        ) {
            Text(
                text = "This removes ${formatBytes(cacheBytes ?: 0L)} of temporary files. Projects, media and settings are not affected.",
                style = AppText.Body,
                color = StudioPalette.TextSecondary
            )
        }
    }
}

// ==================== PRIVACY & PERMISSIONS ====================

@Composable
private fun ColumnScope.SettingsPrivacy(
    viewModel: AppViewModel,
    cloudConsent: Boolean,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val mediaGranted = remember { hasMediaAccess(context) }

    SettingsSubScaffold(title = "Privacy & Permissions", onBack = onBack) {
        NoticeBanner("No silent uploads. Media stays on this device. Only prompts you send from AI Studio are sent to your selected AI provider, and only when cloud processing consent is on.")
        Spacer(Modifier.height(14.dp))

        SectionHeading("Device media access")
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text(text = "Photos, video and audio", style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Used only when you pick media to import.",
                        style = AppText.Secondary,
                        color = StudioPalette.TextSecondary
                    )
                }
                StudioBadge(
                    text = if (mediaGranted) "Granted" else "Not granted",
                    color = if (mediaGranted) StudioPalette.Success else StudioPalette.TextSecondary
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (mediaGranted) {
                    "Media access is granted. You can still review or change it in system settings."
                } else {
                    "AI Motion imports media through the system photo picker and doesn't declare broad media permissions in this build. You can review app permissions in system settings."
                },
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Open system app settings",
                onClick = { openAppSettings(context) },
                icon = AppNavIcons.Shield,
                style = StudioButtonStyle.Secondary,
                fillWidth = true,
                modifier = Modifier.testTag("privacy_open_system_settings")
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Cloud AI consent")
        SettingsCard {
            SettingToggleRow(
                title = "Allow cloud AI processing",
                subtitle = "Explicit consent — off by default. Shared with Settings → AI Agent and AI Studio.",
                checked = cloudConsent,
                onCheckedChange = { viewModel.updateAgentPrefs(viewModel.agentPrefs.value.copy(cloudProcessingConsent = it)) }
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "What is sent to your selected AI provider when you send a prompt:",
                style = AppText.BodyMedium,
                color = StudioPalette.TextPrimary
            )
            Spacer(Modifier.height(6.dp))
            PrivacyBullet("Your prompt text")
            PrivacyBullet("Project structure (name, canvas size, layers, timeline layout) — if enabled")
            PrivacyBullet("Selection and playhead time — if enabled")
            PrivacyBullet("Not sent in this version: preview frames, media files, media analysis and attachments")
            Spacer(Modifier.height(8.dp))
            Text(
                text = "Requests go only to the AI provider you selected in Settings → AI Provider, and only when you send a prompt from AI Studio with cloud processing consent turned on. Nothing is uploaded in the background.",
                style = AppText.Secondary,
                color = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("AI context permissions")
        SettingsCard {
            Text(
                text = "Fine-grained control over what the assistant may read lives in the shared AI Agent settings. There are no duplicate toggles here.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Open AI context permissions",
                onClick = { viewModel.openSettingsRoute(SettingsRoute.AI_AGENT) },
                icon = AppNavIcons.AiStudio,
                style = StudioButtonStyle.Secondary,
                fillWidth = true,
                modifier = Modifier.testTag("privacy_open_ai_agent")
            )
        }
    }
}

@Composable
private fun PrivacyBullet(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top
    ) {
        Box(
            modifier = Modifier
                .padding(top = 7.dp)
                .size(5.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(StudioPalette.Accent)
        )
        Spacer(Modifier.width(8.dp))
        Text(text = text, style = AppText.Secondary, color = StudioPalette.TextSecondary)
    }
}

// ==================== CAPABILITIES ====================

private val comingSoonFeatures = listOf(
    "Expressions" to "Scripted property expressions and drivers.",
    "Puppet / Mesh" to "Pin-based deformation and mesh warping.",
    "Advanced 3D" to "3D layers, cameras and lighting.",
    "Tracking & Rotoscoping" to "Motion tracking and mask-based rotoscoping.",
    "Optical Flow" to "Flow-based retiming and frame interpolation.",
    "Advanced Particles" to "Physics-driven particle systems."
)

@Composable
private fun ColumnScope.SettingsCapabilities(onBack: () -> Unit) {
    val context = LocalContext.current
    val device = remember { readDeviceInfo(context) }

    SettingsSubScaffold(title = "Capabilities", onBack = onBack) {
        SectionHeading("Device")
        SettingsCard {
            SettingInfoRow(title = "Device", value = "${Build.MANUFACTURER} ${Build.MODEL}")
            StudioDivider()
            SettingInfoRow(title = "Android version", value = "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            StudioDivider()
            SettingInfoRow(title = "RAM", value = formatRam(device.totalRamBytes))
            StudioDivider()
            SettingInfoRow(title = "GPU / GLES tier", value = device.glesVersion)
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Core feature support")
        SettingsCard {
            CapabilityRow(
                title = "Timeline editor",
                detail = "Shapes, text, media layers, keyframes and effects run on this device.",
                badge = "Available",
                badgeColor = StudioPalette.Success
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "MP4 export",
                detail = "Renders the composition to an MP4 file on this device.",
                badge = "Available",
                badgeColor = StudioPalette.Success
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "Media import",
                detail = "Images, video and audio are imported through the system picker.",
                badge = "Available",
                badgeColor = StudioPalette.Success
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "AI editing & cloud providers",
                detail = "Sends prompts to your selected provider, validates the drafted JSON patch and applies it atomically to the open project with undo and revert. Plan mode returns a read-only plan.",
                badge = "Available",
                badgeColor = StudioPalette.Success
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "MCP remote tools",
                detail = "Servers can be saved and probed over the network. The assistant currently receives server names as context; live MCP tool calls are not executed yet.",
                badge = "Partial",
                badgeColor = StudioPalette.Warning
            )
            StudioDivider(Modifier.padding(vertical = 6.dp))
            CapabilityRow(
                title = "Voice input",
                detail = "Speech input and real-time audio analysis aren't available.",
                badge = "Not available",
                badgeColor = StudioPalette.TextMuted
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Coming soon")
        Text(
            text = "These features aren't part of the editor engine in this build. They can't be enabled yet.",
            style = AppText.Secondary,
            color = StudioPalette.TextMuted
        )
        Spacer(Modifier.height(8.dp))
        SettingsCard {
            comingSoonFeatures.forEachIndexed { index, (title, detail) ->
                if (index > 0) StudioDivider(Modifier.padding(vertical = 6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Column(Modifier.weight(1f).padding(end = 10.dp)) {
                        Text(text = title, style = AppText.BodyMedium, color = StudioPalette.TextPrimary)
                        Spacer(Modifier.height(2.dp))
                        Text(text = detail, style = AppText.Secondary, color = StudioPalette.TextSecondary)
                    }
                    StudioBadge(text = "Coming Soon", color = StudioPalette.Accent)
                }
            }
        }
    }
}

// ==================== ABOUT ====================

@Composable
private fun ColumnScope.SettingsAbout(
    onBack: () -> Unit,
    onOpenInfo: (InfoPage) -> Unit
) {
    val appName = stringResource(id = R.string.app_name)

    SettingsSubScaffold(title = "About", onBack = onBack) {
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

        Spacer(Modifier.height(16.dp))
        SettingsCard {
            Text(text = "Motion editor", style = AppText.SectionTitle, color = StudioPalette.TextPrimary)
            Spacer(Modifier.height(6.dp))
            Text(
                text = "AI Motion is a timeline-based motion graphics editor. Compose layers, animate properties with keyframes, stack effects and export an MP4 — all on your device.",
                style = AppText.Body,
                color = StudioPalette.TextSecondary
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Licences & notices")
        SettingsCard {
            Text(
                text = "Interface and icon geometry adapted from AbsentMotion under the Apache License 2.0. Inter typeface under the SIL Open Font License 1.1. Full notices ship in THIRD_PARTY_NOTICES.md.",
                style = AppText.Secondary,
                color = StudioPalette.TextSecondary
            )
            Spacer(Modifier.height(10.dp))
            StudioButton(
                text = "Licences & credits",
                onClick = { onOpenInfo(InfoPage.ABOUT) },
                icon = AppNavIcons.About,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
        }

        Spacer(Modifier.height(14.dp))
        SectionHeading("Help")
        SettingsCard {
            StudioButton(
                text = "Help & gestures",
                onClick = { onOpenInfo(InfoPage.HELP) },
                icon = AppNavIcons.Info,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = "Tutorial",
                onClick = { onOpenInfo(InfoPage.TUTORIAL) },
                icon = AppNavIcons.Spark,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
            Spacer(Modifier.height(8.dp))
            StudioButton(
                text = "What's new",
                onClick = { onOpenInfo(InfoPage.WHATS_NEW) },
                icon = TextIcons.Recent,
                style = StudioButtonStyle.Secondary,
                fillWidth = true
            )
        }
    }
}

// ==================== DEVICE / STORAGE HELPERS ====================

private data class DeviceInfo(
    val totalRamBytes: Long,
    val glesVersion: String,
    val cpuCores: Int
)

private fun readDeviceInfo(context: Context): DeviceInfo {
    val activityManager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
    val memInfo = ActivityManager.MemoryInfo()
    runCatching { activityManager?.getMemoryInfo(memInfo) }
    val gles = runCatching {
        activityManager?.deviceConfigurationInfo?.glEsVersion?.let { parseGlesVersion(it) }
    }.getOrNull() ?: "Unknown"
    return DeviceInfo(
        totalRamBytes = memInfo.totalMem,
        glesVersion = gles,
        cpuCores = Runtime.getRuntime().availableProcessors()
    )
}

private fun parseGlesVersion(version: String): String {
    val parts = version.split(".")
    val major = parts.getOrNull(0)?.toIntOrNull() ?: return version
    val minor = parts.getOrNull(1)?.toIntOrNull() ?: 0
    return "OpenGL ES $major.$minor"
}

private fun readStorageInfo(context: Context): Pair<Long, Long> {
    return runCatching {
        val stat = StatFs(context.filesDir.path)
        stat.availableBytes to stat.totalBytes
    }.getOrDefault(0L to 0L)
}

private fun dirSizeBytes(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    return runCatching {
        dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }.getOrDefault(0L)
}

private fun clearCacheDir(context: Context) {
    runCatching {
        context.cacheDir.listFiles()?.forEach { child ->
            runCatching { child.deleteRecursively() }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.1f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

private fun formatRam(bytes: Long): String {
    if (bytes <= 0L) return "Unknown"
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    return String.format(Locale.US, "%.1f GB", gb)
}

private fun hasMediaAccess(context: Context): Boolean {
    val permissions = if (Build.VERSION.SDK_INT >= 33) {
        listOf(
            Manifest.permission.READ_MEDIA_IMAGES,
            Manifest.permission.READ_MEDIA_VIDEO,
            Manifest.permission.READ_MEDIA_AUDIO
        )
    } else {
        listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    return permissions.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }
}

private fun openAppSettings(context: Context) {
    runCatching {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        Toast.makeText(context, "Couldn't open system settings", Toast.LENGTH_SHORT).show()
    }
}
