package com.example

import com.example.data.remote.OpenRouterClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MultiProviderPayloadRobolectricTest {

    @Test
    fun `multi-provider payload builders and text extractors format API requests accurately`() {
        val client = OpenRouterClient()
        val msgs = listOf(
            "system" to "Return JSON only.",
            "user" to "First question",
            "user" to "Follow-up",
            "assistant" to "Previous reply",
            "user" to "Latest question",
        )

        val geminiGrounded = client.buildGeminiRequestBody(msgs, webSearchEnabled = true)
        assertTrue(geminiGrounded.has("tools"))
        assertFalse(geminiGrounded.getJSONObject("generationConfig").has("responseMimeType"))

        val geminiJson = client.buildGeminiRequestBody(msgs, webSearchEnabled = false)
        assertFalse(geminiJson.has("tools"))
        assertEquals("application/json", geminiJson.getJSONObject("generationConfig").getString("responseMimeType"))

        val openAiReasoning = client.buildOpenAiRequestBody(msgs, "o4-mini")
        assertFalse(openAiReasoning.has("temperature"))
        val openAiStandard = client.buildOpenAiRequestBody(msgs, "gpt-4o-mini")
        assertTrue(openAiStandard.has("temperature"))

        val claudeBody = client.buildClaudeRequestBody(msgs, "claude-3-5-haiku-latest")
        assertEquals("Return JSON only.", claudeBody.getString("system"))
        val claudeMsgs = claudeBody.getJSONArray("messages")
        assertEquals(3, claudeMsgs.length()) // user (merged), assistant, user
        assertEquals("user", claudeMsgs.getJSONObject(0).getString("role"))
        assertEquals("assistant", claudeMsgs.getJSONObject(1).getString("role"))
        assertEquals("user", claudeMsgs.getJSONObject(2).getString("role"))

        val (gText, gModel) = client.extractGeminiText(
            """{"modelVersion":"gemini-2.5-flash","candidates":[{"content":{"parts":[{"text":"{\"ok\":true}"}]}}]}""",
            "fallback",
        )
        assertEquals("""{"ok":true}""", gText)
        assertEquals("gemini-2.5-flash", gModel)

        val (cText, cModel) = client.extractClaudeText(
            """{"model":"claude-3-5-haiku","content":[{"type":"text","text":"{\"ok\":true}"}]}""",
            "fallback",
        )
        assertEquals("""{"ok":true}""", cText)
        assertEquals("claude-3-5-haiku", cModel)
    }
}
