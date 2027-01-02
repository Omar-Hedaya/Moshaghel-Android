package dev.anilbeesetti.nextplayer.core.common

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GeminiModelsClientTest {
    @Test
    fun `normalizeModelId trims whitespace and strips models prefix`() {
        assertEquals("gemini-3.5-flash-lite", GeminiModelsClient.normalizeModelId("  "))
        assertEquals("gemini-2.5-flash", GeminiModelsClient.normalizeModelId("models/gemini-2.5-flash"))
        assertEquals("gemini-3.5-flash-lite", GeminiModelsClient.normalizeModelId("gemini-3.5-flash-lite"))
    }

    @Test
    fun `buildGenerateContentUrl uses selected model dynamically`() {
        val url = GeminiModelsClient.buildGenerateContentUrl("models/gemini-2.5-flash", "TEST_KEY")
        assertEquals(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent?key=TEST_KEY",
            url,
        )
    }

    @Test
    fun `parseModelsResponse filters only generateContent models`() {
        val sample = """
            {
              "models": [
                {"name": "models/gemini-3.5-flash-lite", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/text-embedding-004", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent", "countTokens"]}
              ]
            }
        """.trimIndent()
        val parsed = GeminiModelsClient.parseModelsResponse(sample)
        assertEquals(listOf("gemini-2.5-flash", "gemini-3.5-flash-lite"), parsed)
    }

    @Test
    fun `extractErrorMessage parses real JSON error body`() {
        val msg = GeminiModelsClient.extractErrorMessage(
            404,
            """{"error": {"message": "models/foo is not found"}}""",
        )
        assertTrue(msg.contains("HTTP 404"))
        assertTrue(msg.contains("models/foo is not found"))
    }
}
