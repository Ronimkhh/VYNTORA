package com.example.ai

import com.example.model.AgentEffortLevel
import com.example.model.AiProviderConfig
import com.example.model.BuiltInProviderType
import com.example.model.ModelInfo
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.TimeoutCancellationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

object ProviderClients {

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(35, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    /**
     * Reads provider API metadata JSON + model identifier to determine whether the model supports
     * configurable reasoning/thinking efforts, and which levels are supported.
     */
    fun inferSupportedEfforts(
        type: BuiltInProviderType,
        modelId: String,
        rawJson: JSONObject? = null
    ): List<AgentEffortLevel> {
        val thinkingFlag = rawJson?.optBoolean("thinking", false) == true
        val supportedParams = rawJson?.optJSONArray("supported_parameters")?.let { arr ->
            (0 until arr.length()).map { arr.optString(it) }
        } ?: emptyList()
        val reasoningSupported = rawJson?.optJSONObject("reasoning")?.optBoolean("supported", true) == true
        return inferSupportedEffortsFromCapabilities(
            type = type,
            modelId = modelId,
            thinkingFlag = thinkingFlag,
            supportedParameters = supportedParams,
            reasoningSupported = reasoningSupported
        )
    }

    fun inferSupportedEffortsFromCapabilities(
        type: BuiltInProviderType,
        modelId: String,
        thinkingFlag: Boolean = false,
        supportedParameters: List<String> = emptyList(),
        reasoningSupported: Boolean = false
    ): List<AgentEffortLevel> {
        val id = modelId.lowercase().trim()
        if (id.isBlank()) return emptyList()

        // 1. Inspect explicit API capability flags when present in model details
        if (thinkingFlag || reasoningSupported) {
            return AgentEffortLevel.entries.toList()
        }
        val normalizedParams = supportedParameters.map { it.lowercase() }
        if (normalizedParams.any { it == "reasoning" || it == "reasoning_effort" || it == "include_reasoning" }) {
            return AgentEffortLevel.entries.toList()
        }

        // 2. Inspect model family specifications per provider
        return when (type) {
            BuiltInProviderType.GOOGLE_BUILTIN -> when {
                id == "gemini-3.5-flash-lite" -> emptyList()
                else -> AgentEffortLevel.entries.toList()
            }
            BuiltInProviderType.GOOGLE_API_KEY -> {
                if ("gemini-2.5" in id || "gemini-3" in id || "gemini-4" in id || "thinking" in id) {
                    AgentEffortLevel.entries.toList()
                } else {
                    emptyList()
                }
            }
            BuiltInProviderType.OPENAI -> {
                if (id.startsWith("o1") || id.startsWith("o3") || id.startsWith("o4") ||
                    "gpt-5" in id || "reasoning" in id
                ) {
                    AgentEffortLevel.entries.toList()
                } else {
                    emptyList()
                }
            }
            BuiltInProviderType.CLAUDE -> {
                if ("3-7" in id || "sonnet-4" in id || "opus-4" in id || "4-" in id || "thinking" in id) {
                    AgentEffortLevel.entries.toList()
                } else {
                    emptyList()
                }
            }
            BuiltInProviderType.CUSTOM -> {
                if (id.startsWith("o1") || id.startsWith("o3") || id.startsWith("o4") ||
                    "gpt-5" in id || "reasoner" in id || "deepseek-r1" in id ||
                    "qwq" in id || "thinking" in id || "gemini-2.5" in id ||
                    "gemini-3" in id || "claude-3-7" in id || "sonnet-4" in id || "opus-4" in id
                ) {
                    AgentEffortLevel.entries.toList()
                } else {
                    emptyList()
                }
            }
        }
    }

    suspend fun analyzeModelCapabilities(
        provider: AiProviderConfig,
        apiKey: String,
        modelId: String
    ): Result<List<AgentEffortLevel>> = withContext(Dispatchers.IO) {
        runCatching {
            if (provider.type == BuiltInProviderType.GOOGLE_BUILTIN) {
                return@runCatching inferSupportedEfforts(BuiltInProviderType.GOOGLE_BUILTIN, modelId)
            }
            val key = apiKey.trim()
            if (key.isEmpty()) error("API key required to inspect model details.")
            val cleanBase = provider.baseUrl.trim().trimEnd('/')

            val inspectedJson: JSONObject? = when (provider.type) {
                BuiltInProviderType.OPENAI, BuiltInProviderType.CUSTOM -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models/$modelId")
                        .addHeader("Authorization", "Bearer $key")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) JSONObject(resp.body?.string().orEmpty()) else null
                    }
                }
                BuiltInProviderType.CLAUDE -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models/$modelId")
                        .addHeader("x-api-key", key)
                        .addHeader("anthropic-version", "2023-06-01")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) JSONObject(resp.body?.string().orEmpty()) else null
                    }
                }
                BuiltInProviderType.GOOGLE_API_KEY -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models/$modelId?key=$key")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) JSONObject(resp.body?.string().orEmpty()) else null
                    }
                }
                BuiltInProviderType.GOOGLE_BUILTIN -> null
            }
            inferSupportedEfforts(provider.type, modelId, inspectedJson)
        }
    }

    suspend fun testConnection(
        type: BuiltInProviderType,
        baseUrl: String,
        apiKey: String,
        modelId: String? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            if (type == BuiltInProviderType.GOOGLE_BUILTIN) {
                // Real minimal generation through Firebase AI Logic so the status reflects the
                // actual App Check + network + model result instead of assuming success.
                val testModel = modelId?.trim()?.takeIf { it.isNotEmpty() } ?: "gemini-3.5-flash-lite"
                val reply = try {
                    withTimeout(15_000L) {
                        val model = Firebase.ai.generativeModel(
                            modelName = testModel,
                            generationConfig = generationConfig {
                                temperature = 0f
                                maxOutputTokens = 64
                                thinkingConfig {
                                    thinkingLevel = ThinkingLevel.MINIMAL
                                }
                            }
                        )
                        model.generateContent("Reply with OK").text.orEmpty()
                    }
                } catch (e: TimeoutCancellationException) {
                    error("Built-in Gemini did not respond within 15s. Check your connection and App Check setup.")
                }
                if (reply.isBlank()) {
                    error("Built-in Gemini returned an empty reply. Check App Check registration (debug token in debug builds, reCAPTCHA key in release).")
                }
                return@runCatching "Connected via Firebase AI Logic (${reply.trim().take(20)})"
            }
            val key = apiKey.trim()
            if (key.isEmpty()) error("API key is required.")
            val cleanBase = baseUrl.trim().trimEnd('/')

            when (type) {
                BuiltInProviderType.GOOGLE_BUILTIN -> error("Built-in Gemini is handled above.")
                BuiltInProviderType.OPENAI, BuiltInProviderType.CUSTOM -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models")
                        .addHeader("Authorization", "Bearer $key")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(180)}")
                        "Connection OK (${resp.code})"
                    }
                }
                BuiltInProviderType.CLAUDE -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models")
                        .addHeader("x-api-key", key)
                        .addHeader("anthropic-version", "2023-06-01")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(180)}")
                        "Connected to Anthropic (${resp.code})"
                    }
                }
                BuiltInProviderType.GOOGLE_API_KEY -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models?key=$key")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("HTTP ${resp.code}: ${resp.body?.string()?.take(180)}")
                        "Connected to Google AI (${resp.code})"
                    }
                }
            }
        }
    }

    suspend fun fetchModels(
        type: BuiltInProviderType,
        providerName: String,
        baseUrl: String,
        apiKey: String
    ): Result<List<ModelInfo>> = withContext(Dispatchers.IO) {
        runCatching {
            if (type == BuiltInProviderType.GOOGLE_BUILTIN) {
                return@runCatching listOf(
                    ModelInfo("gemini-4-hydrogen", "Gemini 4 Hydrogen", "Google", true, true, true, AgentEffortLevel.entries.toList()),
                    ModelInfo("gemini-3.5-flash-lite", "Gemini 3.5 Flash-Lite", "Google", true, true, true, emptyList()),
                    ModelInfo("gemini-3.8-flash", "Gemini 3.8 Flash", "Google", true, true, true, AgentEffortLevel.entries.toList())
                )
            }
            val key = apiKey.trim()
            if (key.isEmpty()) error("API key is required to fetch models.")
            val cleanBase = baseUrl.trim().trimEnd('/')

            when (type) {
                BuiltInProviderType.OPENAI, BuiltInProviderType.CUSTOM -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models")
                        .addHeader("Authorization", "Bearer $key")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("HTTP ${resp.code}: ${body.take(160)}")
                        val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
                        val list = (0 until data.length()).mapNotNull { i ->
                            val o = data.optJSONObject(i) ?: return@mapNotNull null
                            val id = o.optString("id").orEmpty()
                            if (id.isBlank()) null
                            else ModelInfo(
                                id = id,
                                displayName = id,
                                providerName = providerName,
                                supportedEfforts = inferSupportedEfforts(type, id, o)
                            )
                        }.distinctBy { it.id }
                        if (list.isEmpty()) error("No models returned by endpoint.")
                        list
                    }
                }
                BuiltInProviderType.CLAUDE -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models")
                        .addHeader("x-api-key", key)
                        .addHeader("anthropic-version", "2023-06-01")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("HTTP ${resp.code}: ${body.take(160)}")
                        val data = JSONObject(body).optJSONArray("data") ?: JSONArray()
                        (0 until data.length()).mapNotNull { i ->
                            val o = data.optJSONObject(i) ?: return@mapNotNull null
                            val id = o.optString("id")
                            val disp = o.optString("display_name", id)
                            if (id.isBlank()) null
                            else ModelInfo(
                                id = id,
                                displayName = disp,
                                providerName = "Claude",
                                supportedEfforts = inferSupportedEfforts(type, id, o)
                            )
                        }.distinctBy { it.id }.ifEmpty {
                            listOf(
                                ModelInfo(
                                    "claude-sonnet-4-20250514",
                                    "Claude Sonnet",
                                    "Claude",
                                    supportedEfforts = AgentEffortLevel.entries.toList()
                                )
                            )
                        }
                    }
                }
                BuiltInProviderType.GOOGLE_API_KEY -> {
                    val req = Request.Builder()
                        .url("$cleanBase/models?key=$key")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        val body = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) error("HTTP ${resp.code}: ${body.take(160)}")
                        val data = JSONObject(body).optJSONArray("models") ?: JSONArray()
                        (0 until data.length()).mapNotNull { i ->
                            val o = data.optJSONObject(i) ?: return@mapNotNull null
                            val id = o.optString("name").removePrefix("models/")
                            val disp = o.optString("displayName", id)
                            if (id.isBlank()) null
                            else ModelInfo(
                                id = id,
                                displayName = disp,
                                providerName = "Google",
                                supportedEfforts = inferSupportedEfforts(type, id, o)
                            )
                        }.distinctBy { it.id }
                    }
                }
            }
        }
    }

    suspend fun generateStructuredWithExternalProvider(
        provider: AiProviderConfig,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        userPrompt: String,
        effortLevel: AgentEffortLevel? = null,
        compact: Boolean = false
    ): String = withContext(Dispatchers.IO) {
        val cleanBase = provider.baseUrl.trim().trimEnd('/')
        when (provider.type) {
            BuiltInProviderType.OPENAI, BuiltInProviderType.CUSTOM -> {
                val lowerModel = modelId.lowercase()
                val isReasoningModel = lowerModel.startsWith("o1") || lowerModel.startsWith("o3") ||
                    lowerModel.startsWith("o4") || "gpt-5" in lowerModel
                val payload = JSONObject().apply {
                    put("model", modelId)
                    if (isReasoningModel) {
                        // Reasoning families use max_completion_tokens and reject temperature.
                        put(
                            "reasoning_effort",
                            when {
                                effortLevel != null && !compact -> effortLevel.name.lowercase()
                                else -> "low"
                            }
                        )
                        put("max_completion_tokens", if (compact) 2048 else 4096)
                    } else {
                        if (effortLevel != null && !compact) {
                            put("reasoning_effort", effortLevel.name.lowercase())
                        } else {
                            put("temperature", 0.1)
                        }
                        put("max_tokens", if (compact) 1024 else 4096)
                    }
                    put("response_format", JSONObject().put("type", "json_object"))
                    put("messages", JSONArray().apply {
                        put(JSONObject().put("role", "system").put("content", systemPrompt))
                        put(JSONObject().put("role", "user").put("content", userPrompt))
                    })
                }
                val req = Request.Builder()
                    .url("$cleanBase/chat/completions")
                    .addHeader("Authorization", "Bearer $apiKey")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("${provider.name} HTTP ${resp.code}: ${body.take(220)}")
                    val choices = JSONObject(body).getJSONArray("choices")
                    choices.getJSONObject(0).getJSONObject("message").getString("content")
                }
            }
            BuiltInProviderType.CLAUDE -> {
                val thinkingBudget = if (effortLevel != null && !compact) {
                    when (effortLevel) {
                        AgentEffortLevel.LOW -> 1024
                        AgentEffortLevel.MEDIUM -> 2048
                        AgentEffortLevel.HIGH -> 4096
                    }
                } else {
                    null
                }
                val payload = JSONObject().apply {
                    put("model", modelId)
                    // Anthropic requires max_tokens to exceed the thinking budget.
                    put(
                        "max_tokens",
                        if (compact) 1024 else if (thinkingBudget != null) thinkingBudget + 1024 else 2048
                    )
                    put("system", systemPrompt)
                    if (thinkingBudget != null) {
                        put("thinking", JSONObject().apply {
                            put("type", "enabled")
                            put("budget_tokens", thinkingBudget)
                        })
                    }
                    put("messages", JSONArray().apply {
                        put(JSONObject().put("role", "user").put("content", userPrompt))
                    })
                }
                val req = Request.Builder()
                    .url("$cleanBase/messages")
                    .addHeader("x-api-key", apiKey)
                    .addHeader("anthropic-version", "2023-06-01")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Claude HTTP ${resp.code}: ${body.take(220)}")
                    val content = JSONObject(body).getJSONArray("content")
                    (0 until content.length())
                        .mapNotNull { content.optJSONObject(it) }
                        .firstOrNull { it.optString("type") == "text" || it.has("text") }
                        ?.getString("text")
                        ?: content.getJSONObject(0).getString("text")
                }
            }
            BuiltInProviderType.GOOGLE_API_KEY -> {
                val genConfig = JSONObject()
                    .put("responseMimeType", "application/json")
                    .put("maxOutputTokens", if (compact) 1024 else 4096)
                if (compact) {
                    // Flash models support fully disabling thinking for the low-latency fast path.
                    if ("flash" in modelId.lowercase()) {
                        genConfig.put("thinkingConfig", JSONObject().put("thinkingBudget", 0))
                    }
                } else if (effortLevel != null) {
                    val budget = when (effortLevel) {
                        AgentEffortLevel.LOW -> 1024
                        AgentEffortLevel.MEDIUM -> 4096
                        AgentEffortLevel.HIGH -> 8192
                    }
                    genConfig.put("thinkingConfig", JSONObject().put("thinkingBudget", budget))
                }
                val payload = JSONObject().apply {
                    put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
                    put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", userPrompt)))))
                    put("generationConfig", genConfig)
                }
                val req = Request.Builder()
                    .url("$cleanBase/models/$modelId:generateContent?key=$apiKey")
                    .post(payload.toString().toRequestBody(JSON_MEDIA))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) error("Google API HTTP ${resp.code}: ${body.take(220)}")
                    val cands = JSONObject(body).getJSONArray("candidates")
                    cands.getJSONObject(0).getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
                }
            }
            BuiltInProviderType.GOOGLE_BUILTIN -> error("Built-in Gemini uses Firebase.ai directly.")
        }
    }

    suspend fun fetchSkillFromGitHub(inputUrl: String): Result<Pair<String, String>> = withContext(Dispatchers.IO) {
        runCatching {
            val trimmed = inputUrl.trim()
            val rawUrl = convertGitHubUrlToRaw(trimmed)
            val req = Request.Builder().url(rawUrl).get().build()
            httpClient.newCall(req).execute().use { resp ->
                val text = resp.body?.string().orEmpty()
                if (!resp.isSuccessful || text.isBlank()) {
                    error("Could not fetch skill.md (HTTP ${resp.code}).")
                }
                val name = rawUrl.substringAfterLast('/').removeSuffix(".md").ifBlank { "GitHub Skill" }
                name to text
            }
        }
    }

    suspend fun probeMcpServer(endpointUrl: String, authHeader: String?): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val clean = endpointUrl.trim()
            if (!clean.startsWith("http://") && !clean.startsWith("https://")) {
                error("Endpoint URL must start with http:// or https://")
            }
            val payload = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", 1)
                put("method", "initialize")
                put("params", JSONObject().put("protocolVersion", "2024-11-05"))
            }
            val builder = Request.Builder()
                .url(clean)
                .post(payload.toString().toRequestBody(JSON_MEDIA))
            if (!authHeader.isNullOrBlank()) {
                builder.addHeader("Authorization", authHeader.trim())
            }
            httpClient.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) error("MCP probe failed (HTTP ${resp.code})")
                "Connected (HTTP ${resp.code})"
            }
        }
    }

    private fun convertGitHubUrlToRaw(url: String): String {
        if (url.contains("raw.githubusercontent.com")) return url
        val normalized = url.replace("https://github.com/", "https://raw.githubusercontent.com/")
            .replace("/blob/", "/")
        return if (normalized.endsWith(".md", ignoreCase = true)) normalized
        else "${normalized.trimEnd('/')}/main/SKILL.md"
    }
}
