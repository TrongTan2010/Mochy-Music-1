package com.mochyy.mochymusic.api

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AiModelCatalogServiceTest {

    @Test
    fun `parseGeminiNativeModels keeps generateContent chat models and strips prefix`() {
        val sample = """
            {
              "models": [
                {
                  "name": "models/gemini-2.5-flash",
                  "displayName": "Gemini 2.5 Flash",
                  "inputTokenLimit": 1048576,
                  "supportedGenerationMethods": ["generateContent", "countTokens"]
                },
                {
                  "name": "models/text-embedding-004",
                  "displayName": "Text Embedding 004",
                  "supportedGenerationMethods": ["embedContent"]
                },
                {
                  "name": "models/gemini-2.5-flash-tts",
                  "displayName": "Gemini 2.5 Flash TTS",
                  "supportedGenerationMethods": ["generateContent"]
                },
                {
                  "name": "models/gemma-3-27b-it",
                  "displayName": "Gemma 3 27B",
                  "inputTokenLimit": 131072,
                  "supportedGenerationMethods": ["generateContent"]
                }
              ],
              "nextPageToken": "page2"
            }
        """.trimIndent()

        val (models, nextToken) = AiModelCatalogService.parseGeminiNativeModels(sample)
        assertEquals("page2", nextToken)
        assertEquals(2, models.size)
        assertEquals("gemini-2.5-flash", models[0].id)
        assertEquals(1048576, models[0].contextTokens)
        assertTrue(models[0].isRecommended)
        assertTrue(models[0].isFree)
        assertEquals("gemma-3-27b-it", models[1].id)
    }

    @Test
    fun `parseOpenRouterModels detects zero pricing and excludes non-text output models`() {
        val sample = """
            {
              "data": [
                {
                  "id": "google/gemini-2.5-flash",
                  "name": "Google: Gemini 2.5 Flash",
                  "context_length": 1048576,
                  "architecture": {"output_modalities": ["text"]},
                  "pricing": {"prompt": "0.00000015", "completion": "0.0000006"}
                },
                {
                  "id": "deepseek/deepseek-chat-v3:free",
                  "name": "DeepSeek: V3 (free)",
                  "context_length": 163840,
                  "architecture": {"output_modalities": ["text"]},
                  "pricing": {"prompt": "0", "completion": "0"}
                },
                {
                  "id": "black-forest-labs/flux-pro",
                  "name": "FLUX Pro",
                  "architecture": {"output_modalities": ["image"]},
                  "pricing": {"prompt": "0", "completion": "0"}
                }
              ]
            }
        """.trimIndent()

        val models = AiModelCatalogService.parseOpenRouterModels(sample)
        assertEquals(2, models.size)
        // Free recommended model ranked first
        assertEquals("deepseek/deepseek-chat-v3:free", models[0].id)
        assertTrue(models[0].isFree)
        assertEquals("google/gemini-2.5-flash", models[1].id)
        assertFalse(models[1].isFree)

        val geminiPreview = AiModelCatalogService.extractPublicVendorPreview(models, listOf("google/"), "Gemini")
        assertEquals(1, geminiPreview.size)
        assertEquals("gemini-2.5-flash", geminiPreview[0].id)
        assertEquals("Gemini 2.5 Flash", geminiPreview[0].displayName)
    }

    @Test
    fun `customModelsEndpoints preserves query params and rejects non-https`() {
        assertTrue(AiModelCatalogService.customModelsEndpoints("http://example.com/v1").isEmpty())

        val endpoints = AiModelCatalogService.customModelsEndpoints(
            "https://my-proxy.example.com/openai/v1/chat/completions?api-version=2025-01"
        )
        assertTrue(endpoints.isNotEmpty())
        assertEquals(
            "https://my-proxy.example.com/openai/v1/models?api-version=2025-01",
            endpoints.first().toString(),
        )
        assertNull(formatContextTokens(0))
        assertEquals("1M ctx", formatContextTokens(1_048_576))
        assertEquals("128K ctx", formatContextTokens(128_000))
    }
}
