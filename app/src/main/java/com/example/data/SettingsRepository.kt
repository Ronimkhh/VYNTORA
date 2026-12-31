package com.example.data

import android.content.Context
import com.example.ai.ProviderClients
import com.example.model.AgentEffortLevel
import com.example.model.AiProviderConfig
import com.example.model.AiToolPermission
import com.example.model.AnimationSpeed
import com.example.model.BuiltInProviderType
import com.example.model.ChatChangeCard
import com.example.model.ChatMessage
import com.example.model.ChatSession
import com.example.model.McpServerConfig
import com.example.model.ModelInfo
import com.example.model.SkillEntry
import com.example.model.WorkedStep
import com.example.model.WorkedStepStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

class SettingsRepository(private val context: Context) {

    val keyVault = KeyVault(context)
    private val prefsFile = File(context.filesDir, "ai_motion_settings.json")
    private val chatsFile = File(context.filesDir, "ai_motion_chats.json")

    private val _themeId = MutableStateFlow("claude_warm")
    val themeId: StateFlow<String> = _themeId.asStateFlow()

    private val _animationSpeed = MutableStateFlow(AnimationSpeed.NORMAL)
    val animationSpeed: StateFlow<AnimationSpeed> = _animationSpeed.asStateFlow()

    private val _hasCompletedOnboarding = MutableStateFlow(false)
    val hasCompletedOnboarding: StateFlow<Boolean> = _hasCompletedOnboarding.asStateFlow()

    private val _providers = MutableStateFlow<List<AiProviderConfig>>(defaultProviders())
    val providers: StateFlow<List<AiProviderConfig>> = _providers.asStateFlow()

    private val _selectedProviderId = MutableStateFlow("provider_google_builtin")
    val selectedProviderId: StateFlow<String> = _selectedProviderId.asStateFlow()

    private val _selectedModelId = MutableStateFlow("gemini-4-hydrogen")
    val selectedModelId: StateFlow<String> = _selectedModelId.asStateFlow()

    private val _skills = MutableStateFlow<List<SkillEntry>>(emptyList())
    val skills: StateFlow<List<SkillEntry>> = _skills.asStateFlow()

    private val _mcpServers = MutableStateFlow<List<McpServerConfig>>(emptyList())
    val mcpServers: StateFlow<List<McpServerConfig>> = _mcpServers.asStateFlow()

    private val _toolPermissions = MutableStateFlow(defaultToolPermissions())
    val toolPermissions: StateFlow<List<AiToolPermission>> = _toolPermissions.asStateFlow()

    private val _chatSessions = MutableStateFlow<List<ChatSession>>(emptyList())
    val chatSessions: StateFlow<List<ChatSession>> = _chatSessions.asStateFlow()

    private val _favouriteEffectIds = MutableStateFlow<Set<String>>(setOf("beat_glow", "motion_blur", "pulse_opacity"))
    val favouriteEffectIds: StateFlow<Set<String>> = _favouriteEffectIds.asStateFlow()

    private val _recentEffectIds = MutableStateFlow<List<String>>(listOf("beat_glow", "motion_blur", "deep_glow", "liquid_glass"))
    val recentEffectIds: StateFlow<List<String>> = _recentEffectIds.asStateFlow()

    init {
        loadSettings()
        loadChats()
    }

    fun setTheme(themeId: String) {
        _themeId.value = themeId
        saveSettings()
    }

    fun setAnimationSpeed(speed: AnimationSpeed) {
        _animationSpeed.value = speed
        saveSettings()
    }

    fun markOnboardingShown() {
        if (!_hasCompletedOnboarding.value) {
            _hasCompletedOnboarding.value = true
            saveSettings()
        }
    }

    fun selectProviderAndModel(providerId: String, modelId: String) {
        _selectedProviderId.value = providerId
        _selectedModelId.value = modelId
        _providers.value = _providers.value.map {
            if (it.id == providerId) it.copy(selectedModel = modelId) else it
        }
        saveSettings()
    }

    fun saveProvider(
        existingId: String?,
        type: BuiltInProviderType,
        name: String,
        baseUrl: String,
        rawApiKey: String?,
        fetchedModels: List<ModelInfo> = emptyList()
    ): AiProviderConfig {
        val id = existingId ?: "provider_${UUID.randomUUID().toString().take(8)}"
        if (!rawApiKey.isNullOrBlank()) {
            keyVault.saveSecret(id, rawApiKey)
        }
        val storedKey = keyVault.readSecret(id).orEmpty()
        val masked = keyVault.maskKey(storedKey)

        val currentList = _providers.value.toMutableList()
        val existingIdx = currentList.indexOfFirst { it.id == id }
        val defaultModels = when (type) {
            BuiltInProviderType.GOOGLE_BUILTIN -> builtInGeminiModels()
            BuiltInProviderType.OPENAI -> listOf(
                ModelInfo("gpt-4o", "GPT-4o", "OpenAI", true, true, true, emptyList()),
                ModelInfo("gpt-4.1", "GPT-4.1", "OpenAI", true, true, true, emptyList()),
                ModelInfo("o4-mini", "o4-mini", "OpenAI", true, true, true, AgentEffortLevel.entries.toList())
            )
            BuiltInProviderType.CLAUDE -> listOf(
                ModelInfo("claude-sonnet-4-20250514", "Claude Sonnet", "Claude", true, true, true, AgentEffortLevel.entries.toList()),
                ModelInfo("claude-3-7-sonnet-20250219", "Claude 3.7 Sonnet", "Claude", true, true, true, AgentEffortLevel.entries.toList())
            )
            BuiltInProviderType.GOOGLE_API_KEY -> listOf(
                ModelInfo("gemini-2.5-flash", "Gemini 2.5 Flash", "Google", true, true, true, AgentEffortLevel.entries.toList()),
                ModelInfo("gemini-2.5-pro", "Gemini 2.5 Pro", "Google", true, true, true, AgentEffortLevel.entries.toList())
            )
            BuiltInProviderType.CUSTOM -> emptyList()
        }
        val models = if (fetchedModels.isNotEmpty()) fetchedModels else {
            (existingIdx.takeIf { it >= 0 }?.let { currentList[it].availableModels } ?: defaultModels)
        }
        val selectedModel = models.firstOrNull()?.id ?: (existingIdx.takeIf { it >= 0 }?.let { currentList[it].selectedModel } ?: "custom-model")

        val config = AiProviderConfig(
            id = id,
            type = type,
            name = name.trim().ifBlank { type.displayName },
            baseUrl = baseUrl.trim(),
            hasApiKey = storedKey.isNotEmpty(),
            maskedKey = masked,
            selectedModel = selectedModel,
            availableModels = models,
            isBuiltIn = existingIdx >= 0 && currentList[existingIdx].isBuiltIn
        )
        if (existingIdx >= 0) currentList[existingIdx] = config else currentList.add(config)
        _providers.value = currentList
        saveSettings()
        return config
    }

    fun updateProviderModels(providerId: String, models: List<ModelInfo>) {
        if (models.isEmpty()) return
        _providers.value = _providers.value.map { p ->
            if (p.id == providerId) {
                p.copy(
                    availableModels = models,
                    selectedModel = if (models.any { it.id == p.selectedModel }) p.selectedModel else models.first().id
                )
            } else p
        }
        saveSettings()
    }

    fun updateModelSupportedEfforts(providerId: String, modelId: String, efforts: List<AgentEffortLevel>) {
        _providers.value = _providers.value.map { p ->
            if (p.id == providerId) {
                p.copy(
                    availableModels = p.availableModels.map { m ->
                        if (m.id == modelId) m.copy(supportedEfforts = efforts) else m
                    }
                )
            } else p
        }
        saveSettings()
    }

    fun deleteProvider(providerId: String) {
        val target = _providers.value.firstOrNull { it.id == providerId } ?: return
        if (target.isBuiltIn) {
            // Clear key only for built-in providers
            keyVault.deleteSecret(providerId)
            _providers.value = _providers.value.map {
                if (it.id == providerId) it.copy(hasApiKey = false, maskedKey = "") else it
            }
        } else {
            keyVault.deleteSecret(providerId)
            _providers.value = _providers.value.filterNot { it.id == providerId }
            if (_selectedProviderId.value == providerId) {
                _selectedProviderId.value = "provider_google_builtin"
                _selectedModelId.value = "gemini-4-hydrogen"
            }
        }
        saveSettings()
    }

    fun readProviderApiKey(providerId: String): String? = keyVault.readSecret(providerId)

    /**
     * Saves or clears a provider API key in the on-device vault and refreshes the masked
     * preview without touching the network or the selected model.
     */
    fun updateProviderKeyLocal(providerId: String, rawApiKey: String) {
        val target = _providers.value.firstOrNull { it.id == providerId } ?: return
        val clean = rawApiKey.trim()
        if (clean.isNotEmpty()) {
            keyVault.saveSecret(providerId, clean)
        } else {
            keyVault.deleteSecret(providerId)
        }
        val stored = keyVault.readSecret(providerId).orEmpty()
        val masked = keyVault.maskKey(stored)
        _providers.value = _providers.value.map {
            if (it.id == providerId) {
                it.copy(hasApiKey = stored.isNotEmpty(), maskedKey = masked)
            } else it
        }
        saveSettings()
    }

    /** Local-only endpoint update; does not probe or validate the URL. */
    fun updateProviderEndpointLocal(providerId: String, baseUrl: String) {
        val target = _providers.value.firstOrNull { it.id == providerId } ?: return
        if (target.isBuiltIn && target.type == BuiltInProviderType.GOOGLE_BUILTIN) return
        _providers.value = _providers.value.map {
            if (it.id == providerId) it.copy(baseUrl = baseUrl.trim()) else it
        }
        saveSettings()
    }

    fun addSkill(skill: SkillEntry) {
        _skills.value = listOf(skill) + _skills.value.filterNot { it.id == skill.id }
        saveSettings()
    }

    fun removeSkill(skillId: String) {
        _skills.value = _skills.value.filterNot { it.id == skillId }
        saveSettings()
    }

    fun addOrUpdateMcpServer(server: McpServerConfig, rawAuthHeader: String?) {
        val keyId = "mcp_${server.id}"
        if (!rawAuthHeader.isNullOrBlank()) {
            keyVault.saveSecret(keyId, rawAuthHeader)
        }
        val stored = keyVault.readSecret(keyId).orEmpty()
        val finalServer = server.copy(
            hasAuthHeader = stored.isNotEmpty(),
            authHeaderMasked = keyVault.maskKey(stored)
        )
        _mcpServers.value = listOf(finalServer) + _mcpServers.value.filterNot { it.id == server.id }
        saveSettings()
    }

    fun removeMcpServer(serverId: String) {
        keyVault.deleteSecret("mcp_$serverId")
        _mcpServers.value = _mcpServers.value.filterNot { it.id == serverId }
        saveSettings()
    }

    fun toggleToolPermission(toolId: String) {
        _toolPermissions.value = _toolPermissions.value.map {
            if (it.id == toolId) it.copy(enabled = !it.enabled) else it
        }
        saveSettings()
    }

    fun setAllToolPermissions(enabled: Boolean) {
        _toolPermissions.value = _toolPermissions.value.map { it.copy(enabled = enabled) }
        saveSettings()
    }

    fun toggleFavouriteEffect(effectId: String) {
        val cur = _favouriteEffectIds.value.toMutableSet()
        if (!cur.add(effectId)) cur.remove(effectId)
        _favouriteEffectIds.value = cur
        saveSettings()
    }

    fun recordRecentEffect(effectId: String) {
        _recentEffectIds.value = (listOf(effectId) + _recentEffectIds.value.filterNot { it == effectId }).take(12)
        saveSettings()
    }

    fun upsertChatSession(session: ChatSession) {
        val list = _chatSessions.value.toMutableList()
        val idx = list.indexOfFirst { it.id == session.id }
        if (idx >= 0) list[idx] = session else list.add(0, session)
        _chatSessions.value = list.sortedWith(
            compareByDescending<ChatSession> { it.pinned }.thenByDescending { it.updatedAtMs }
        )
        saveChats()
    }

    fun togglePinChat(chatId: String) {
        _chatSessions.value = _chatSessions.value.map {
            if (it.id == chatId) it.copy(pinned = !it.pinned) else it
        }.sortedWith(compareByDescending<ChatSession> { it.pinned }.thenByDescending { it.updatedAtMs })
        saveChats()
    }

    fun renameChat(chatId: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        _chatSessions.value = _chatSessions.value.map {
            if (it.id == chatId) it.copy(title = clean) else it
        }
        saveChats()
    }

    fun deleteChat(chatId: String) {
        _chatSessions.value = _chatSessions.value.filterNot { it.id == chatId }
        saveChats()
    }

    private fun saveSettings() {
        val root = JSONObject().apply {
            put("themeId", _themeId.value)
            put("animationSpeed", _animationSpeed.value.name)
            put("hasCompletedOnboarding", _hasCompletedOnboarding.value)
            put("selectedProviderId", _selectedProviderId.value)
            put("selectedModelId", _selectedModelId.value)
            put("providers", JSONArray().apply {
                _providers.value.forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id)
                        put("type", p.type.name)
                        put("name", p.name)
                        put("baseUrl", p.baseUrl)
                        put("hasApiKey", p.hasApiKey)
                        put("maskedKey", p.maskedKey)
                        put("selectedModel", p.selectedModel)
                        put("isBuiltIn", p.isBuiltIn)
                        put("models", JSONArray().apply {
                            p.availableModels.forEach { m ->
                                put(JSONObject().apply {
                                    put("id", m.id)
                                    put("displayName", m.displayName)
                                    put("providerName", m.providerName)
                                    put("supportsVision", m.supportsVision)
                                    put("supportsStructuredJson", m.supportsStructuredJson)
                                    put("supportsTools", m.supportsTools)
                                    put("supportedEfforts", JSONArray(m.supportedEfforts.map { it.name }))
                                })
                            }
                        })
                    })
                }
            })
            put("skills", JSONArray().apply {
                _skills.value.forEach { s ->
                    put(JSONObject().apply {
                        put("id", s.id)
                        put("name", s.name)
                        put("source", s.source)
                        put("content", s.content)
                        put("addedAtMs", s.addedAtMs)
                    })
                }
            })
            put("mcpServers", JSONArray().apply {
                _mcpServers.value.forEach { m ->
                    put(JSONObject().apply {
                        put("id", m.id)
                        put("name", m.name)
                        put("endpointUrl", m.endpointUrl)
                        put("transport", m.transport)
                        put("authHeaderMasked", m.authHeaderMasked)
                        put("hasAuthHeader", m.hasAuthHeader)
                        put("connected", m.connected)
                        put("lastStatus", m.lastStatus)
                    })
                }
            })
            put("toolPermissions", JSONArray().apply {
                _toolPermissions.value.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("enabled", t.enabled)
                    })
                }
            })
            put("favouriteEffects", JSONArray(_favouriteEffectIds.value.toList()))
            put("recentEffects", JSONArray(_recentEffectIds.value))
        }
        prefsFile.writeText(root.toString())
    }

    private fun loadSettings() {
        if (!prefsFile.exists()) return
        runCatching {
            val root = JSONObject(prefsFile.readText())
            _themeId.value = root.optString("themeId", "claude_warm")
            _animationSpeed.value = runCatching {
                AnimationSpeed.valueOf(root.optString("animationSpeed", AnimationSpeed.NORMAL.name))
            }.getOrDefault(AnimationSpeed.NORMAL)
            _hasCompletedOnboarding.value = root.optBoolean("hasCompletedOnboarding", false)
            _selectedProviderId.value = root.optString("selectedProviderId", "provider_google_builtin")
            _selectedModelId.value = root.optString("selectedModelId", "gemini-4-hydrogen")

            val pArr = root.optJSONArray("providers")
            if (pArr != null && pArr.length() > 0) {
                _providers.value = (0 until pArr.length()).map { i ->
                    val o = pArr.getJSONObject(i)
                    val pType = runCatching { BuiltInProviderType.valueOf(o.optString("type")) }
                        .getOrDefault(BuiltInProviderType.CUSTOM)
                    val hasKey = o.optBoolean("hasApiKey", false)
                    val mArr = o.optJSONArray("models")
                    val models = if (mArr != null) {
                        (0 until mArr.length()).map { j ->
                            val mo = mArr.getJSONObject(j)
                            val modelId = mo.getString("id")
                            val savedEffortsArr = mo.optJSONArray("supportedEfforts")
                            val parsedEfforts = if (savedEffortsArr != null) {
                                (0 until savedEffortsArr.length()).mapNotNull { k ->
                                    runCatching { AgentEffortLevel.valueOf(savedEffortsArr.getString(k)) }.getOrNull()
                                }
                            } else if (pType == BuiltInProviderType.GOOGLE_BUILTIN || hasKey) {
                                ProviderClients.inferSupportedEfforts(pType, modelId)
                            } else {
                                emptyList()
                            }
                            ModelInfo(
                                id = modelId,
                                displayName = mo.optString("displayName", modelId),
                                providerName = mo.optString("providerName", "Provider"),
                                supportsVision = mo.optBoolean("supportsVision", true),
                                supportsStructuredJson = mo.optBoolean("supportsStructuredJson", true),
                                supportsTools = mo.optBoolean("supportsTools", true),
                                supportedEfforts = parsedEfforts
                            )
                        }
                    } else emptyList()
                    AiProviderConfig(
                        id = o.getString("id"),
                        type = pType,
                        name = o.getString("name"),
                        baseUrl = o.optString("baseUrl", ""),
                        hasApiKey = hasKey,
                        maskedKey = o.optString("maskedKey", ""),
                        selectedModel = o.optString("selectedModel", ""),
                        availableModels = models,
                        isBuiltIn = o.optBoolean("isBuiltIn", false)
                    )
                }
            }
            val sArr = root.optJSONArray("skills")
            if (sArr != null) {
                _skills.value = (0 until sArr.length()).map { i ->
                    val o = sArr.getJSONObject(i)
                    SkillEntry(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        source = o.optString("source", ""),
                        content = o.optString("content", ""),
                        addedAtMs = o.optLong("addedAtMs", 0L)
                    )
                }
            }
            val mcpArr = root.optJSONArray("mcpServers")
            if (mcpArr != null) {
                _mcpServers.value = (0 until mcpArr.length()).map { i ->
                    val o = mcpArr.getJSONObject(i)
                    McpServerConfig(
                        id = o.getString("id"),
                        name = o.getString("name"),
                        endpointUrl = o.getString("endpointUrl"),
                        transport = o.optString("transport", "HTTP/SSE"),
                        authHeaderMasked = o.optString("authHeaderMasked", ""),
                        hasAuthHeader = o.optBoolean("hasAuthHeader", false),
                        connected = o.optBoolean("connected", false),
                        lastStatus = o.optString("lastStatus", "Configured")
                    )
                }
            }
            val permArr = root.optJSONArray("toolPermissions")
            if (permArr != null) {
                val map = (0 until permArr.length()).associate { i ->
                    val o = permArr.getJSONObject(i)
                    o.getString("id") to o.optBoolean("enabled", true)
                }
                _toolPermissions.value = defaultToolPermissions().map { t ->
                    t.copy(enabled = map[t.id] ?: t.enabled)
                }
            }
            root.optJSONArray("favouriteEffects")?.let { arr ->
                _favouriteEffectIds.value = (0 until arr.length()).map { arr.getString(it) }.toSet()
            }
            root.optJSONArray("recentEffects")?.let { arr ->
                _recentEffectIds.value = (0 until arr.length()).map { arr.getString(it) }
            }
        }
    }

    private fun saveChats() {
        val arr = JSONArray()
        _chatSessions.value.forEach { s ->
            arr.put(JSONObject().apply {
                put("id", s.id)
                put("title", s.title)
                put("pinned", s.pinned)
                put("updatedAtMs", s.updatedAtMs)
                if (s.projectId != null) put("projectId", s.projectId)
                put("messages", JSONArray().apply {
                    s.messages.forEach { m ->
                        put(JSONObject().apply {
                            put("id", m.id)
                            put("isUser", m.isUser)
                            put("text", m.text)
                            put("timestampMs", m.timestampMs)
                            if (m.attachmentName != null) put("attachmentName", m.attachmentName)
                            put("totalDurationMs", m.totalDurationMs)
                            put("toolCallCount", m.toolCallCount)
                            put("thoughtCount", m.thoughtCount)
                            put("failedCount", m.failedCount)
                            if (m.projectId != null) put("projectId", m.projectId)
                            if (m.errorMessage != null) put("errorMessage", m.errorMessage)
                            put("workedSteps", JSONArray().apply {
                                m.workedSteps.forEach { w ->
                                    put(JSONObject().apply {
                                        put("id", w.id)
                                        put("title", w.title)
                                        put("detail", w.detail)
                                        put("status", w.status.name)
                                        put("durationMs", w.durationMs)
                                        if (w.exitCode != null) put("exitCode", w.exitCode)
                                        put("isThought", w.isThought)
                                        put("isFileArtifact", w.isFileArtifact)
                                        if (w.toolName != null) put("toolName", w.toolName)
                                    })
                                }
                            })
                            put("changeCards", JSONArray().apply {
                                m.changeCards.forEach { c ->
                                    put(JSONObject().apply {
                                        put("layerId", c.layerId)
                                        put("layerName", c.layerName)
                                        put("description", c.description)
                                    })
                                }
                            })
                        })
                    }
                })
            })
        }
        chatsFile.writeText(arr.toString())
    }

    private fun loadChats() {
        if (!chatsFile.exists()) return
        runCatching {
            val arr = JSONArray(chatsFile.readText())
            _chatSessions.value = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                val msgsArr = o.optJSONArray("messages") ?: JSONArray()
                val msgs = (0 until msgsArr.length()).map { j ->
                    val mo = msgsArr.getJSONObject(j)
                    val stepsArr = mo.optJSONArray("workedSteps") ?: JSONArray()
                    val steps = (0 until stepsArr.length()).map { k ->
                        val so = stepsArr.getJSONObject(k)
                        WorkedStep(
                            id = so.getString("id"),
                            title = so.getString("title"),
                            detail = so.optString("detail", ""),
                            status = runCatching { WorkedStepStatus.valueOf(so.optString("status")) }
                                .getOrDefault(WorkedStepStatus.SUCCEEDED),
                            durationMs = so.optLong("durationMs", 0L),
                            exitCode = if (so.has("exitCode")) so.optInt("exitCode") else null,
                            isThought = so.optBoolean("isThought", false),
                            isFileArtifact = so.optBoolean("isFileArtifact", false),
                            toolName = if (so.has("toolName")) so.optString("toolName") else null
                        )
                    }
                    val cardsArr = mo.optJSONArray("changeCards") ?: JSONArray()
                    val cards = (0 until cardsArr.length()).map { k ->
                        val co = cardsArr.getJSONObject(k)
                        ChatChangeCard(
                            layerId = co.getString("layerId"),
                            layerName = co.getString("layerName"),
                            description = co.optString("description", "")
                        )
                    }
                    ChatMessage(
                        id = mo.getString("id"),
                        isUser = mo.optBoolean("isUser", false),
                        text = mo.optString("text", ""),
                        timestampMs = mo.optLong("timestampMs", 0L),
                        attachmentName = if (mo.has("attachmentName")) mo.optString("attachmentName") else null,
                        totalDurationMs = mo.optLong("totalDurationMs", 0L),
                        toolCallCount = mo.optInt("toolCallCount", 0),
                        thoughtCount = mo.optInt("thoughtCount", 0),
                        failedCount = mo.optInt("failedCount", 0),
                        workedSteps = steps,
                        changeCards = cards,
                        projectId = if (mo.has("projectId")) mo.optString("projectId") else null,
                        errorMessage = if (mo.has("errorMessage")) mo.optString("errorMessage") else null
                    )
                }
                ChatSession(
                    id = o.getString("id"),
                    title = o.optString("title", "Chat"),
                    pinned = o.optBoolean("pinned", false),
                    updatedAtMs = o.optLong("updatedAtMs", 0L),
                    projectId = if (o.has("projectId")) o.optString("projectId") else null,
                    messages = msgs
                )
            }
        }
    }

    private fun builtInGeminiModels(): List<ModelInfo> = listOf(
        ModelInfo("gemini-4-hydrogen", "Gemini 4 Hydrogen", "Google", true, true, true, AgentEffortLevel.entries.toList()),
        ModelInfo("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", "Google", true, true, true, emptyList()),
        ModelInfo("gemini-3.8-flash", "Gemini 3.8 Flash", "Google", true, true, true, AgentEffortLevel.entries.toList())
    )

    private fun defaultProviders(): List<AiProviderConfig> = listOf(
        AiProviderConfig(
            id = "provider_google_builtin",
            type = BuiltInProviderType.GOOGLE_BUILTIN,
            name = "Google Gemini (Built-in)",
            baseUrl = "Firebase AI Logic",
            hasApiKey = true,
            maskedKey = "App Check Verified",
            selectedModel = "gemini-4-hydrogen",
            availableModels = builtInGeminiModels(),
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = "provider_openai",
            type = BuiltInProviderType.OPENAI,
            name = "OpenAI",
            baseUrl = "https://api.openai.com/v1",
            selectedModel = "gpt-4o",
            availableModels = listOf(
                ModelInfo("gpt-4o", "GPT-4o", "OpenAI", true, true, true, emptyList()),
                ModelInfo("gpt-4.1", "GPT-4.1", "OpenAI", true, true, true, emptyList()),
                ModelInfo("o4-mini", "o4-mini", "OpenAI", true, true, true, AgentEffortLevel.entries.toList())
            ),
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = "provider_claude",
            type = BuiltInProviderType.CLAUDE,
            name = "Claude",
            baseUrl = "https://api.anthropic.com/v1",
            selectedModel = "claude-sonnet-4-20250514",
            availableModels = listOf(
                ModelInfo("claude-sonnet-4-20250514", "Claude Sonnet", "Claude", true, true, true, AgentEffortLevel.entries.toList()),
                ModelInfo("claude-3-7-sonnet-20250219", "Claude 3.7 Sonnet", "Claude", true, true, true, AgentEffortLevel.entries.toList())
            ),
            isBuiltIn = true
        ),
        AiProviderConfig(
            id = "provider_google_key",
            type = BuiltInProviderType.GOOGLE_API_KEY,
            name = "Google (API Key)",
            baseUrl = "https://generativelanguage.googleapis.com/v1beta",
            selectedModel = "gemini-2.5-flash",
            availableModels = listOf(
                ModelInfo("gemini-2.5-flash", "Gemini 2.5 Flash", "Google", true, true, true, AgentEffortLevel.entries.toList()),
                ModelInfo("gemini-2.5-pro", "Gemini 2.5 Pro", "Google", true, true, true, AgentEffortLevel.entries.toList())
            ),
            isBuiltIn = true
        )
    )

    private fun defaultToolPermissions(): List<AiToolPermission> = listOf(
        AiToolPermission("set_project_properties", "Set Project Properties", "Rename project, resize canvas, change fps or duration"),
        AiToolPermission("add_layer", "Add Layer", "Create shapes, text, groups, null objects, or cameras"),
        AiToolPermission("update_layer", "Update Layer", "Move, scale, rotate, skew, recolor, or style layers"),
        AiToolPermission("remove_layer", "Remove Layer", "Delete layers from the timeline"),
        AiToolPermission("reorder_layers", "Reorder Layers", "Change layer stacking order"),
        AiToolPermission("set_layer_timing", "Set Layer Timing", "Trim or move layer start/end timestamps"),
        AiToolPermission("manage_keyframes", "Manage Keyframes", "Add, update, or remove property & effect keyframes"),
        AiToolPermission("manage_effects", "Manage Effects", "Add, tune, reorder, or remove layer effects"),
        AiToolPermission("set_asset", "Set Asset", "Attach imported project media assets to layers"),
        AiToolPermission("add_marker", "Add Marker", "Add beat or bookmark markers to the timeline")
    )
}
