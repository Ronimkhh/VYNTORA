package com.example

import com.example.model.ModelInfo
import com.example.ui.screens.filterProviderModels
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelPickerFilterTest {

    private val models = listOf(
        ModelInfo(id = "gpt-4.1", displayName = "GPT-4.1", providerName = "OpenAI"),
        ModelInfo(id = "gemini-2.5-pro", displayName = "Gemini 2.5 Pro", providerName = "Google"),
        ModelInfo(id = "claude-sonnet-4", displayName = "Claude Sonnet 4", providerName = "Anthropic")
    )

    @Test
    fun blankSearchReturnsAllModels() {
        assertEquals(models, filterProviderModels(models, "   "))
    }

    @Test
    fun searchMatchesIdNameAndProviderIgnoringCase() {
        assertEquals(listOf("gpt-4.1"), filterProviderModels(models, " GPT ").map { it.id })
        assertEquals(listOf("gemini-2.5-pro"), filterProviderModels(models, "gemini").map { it.id })
        assertEquals(listOf("claude-sonnet-4"), filterProviderModels(models, "ANTHROPIC").map { it.id })
    }

    @Test
    fun unmatchedSearchReturnsEmpty() {
        assertTrue(filterProviderModels(models, "no-such-model").isEmpty())
    }
}
