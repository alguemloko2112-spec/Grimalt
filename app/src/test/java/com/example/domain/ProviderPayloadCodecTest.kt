package com.example.domain

import com.example.domain.llm.CapabilityMatrix
import com.example.domain.llm.ChatTurnMessage
import com.example.domain.llm.LlmRequestPayload
import com.example.domain.llm.ParsedProviderBody
import com.example.domain.llm.ProviderPayloadCodec
import com.example.domain.llm.ProviderType
import com.example.domain.llm.TaskRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProviderPayloadCodecTest {

    private val codec = ProviderPayloadCodec()

    private fun sampleRequest(
        history: List<ChatTurnMessage> = listOf(
            ChatTurnMessage("user", "Abro a porta."),
            ChatTurnMessage("assistant", "A sala cheira a mofo."),
        )
    ) = LlmRequestPayload(
        taskRole = TaskRole.NARRATION,
        systemPromptPrefix = "SYSTEM_PREFIX_ESTAVEL",
        dynamicMemoryContext = "MEMORIA_ATUAL",
        historyMessages = history,
        userPrompt = "Examino o altar.",
        maxOutputTokens = 700,
        temperature = 0.7,
    )

    @Test
    fun `gemini uses model role and x-goog-api-key header`() {
        val caps = CapabilityMatrix.resolve(ProviderType.GEMINI, "gemini-2.5-pro")
        val req = codec.buildRequest(
            providerType = ProviderType.GEMINI,
            baseUrl = ProviderType.GEMINI.defaultBaseUrl,
            apiKey = "gem-secret",
            modelId = "gemini-2.5-pro",
            request = sampleRequest(),
            capabilities = caps,
        )
        assertTrue(req.url.endsWith("/models/gemini-2.5-pro:generateContent"))
        assertEquals("gem-secret", req.headers["x-goog-api-key"])
        assertTrue(req.jsonBody.contains("\"role\":\"model\""))
        assertFalse(req.jsonBody.contains("\"role\":\"assistant\""))

        val parsed = codec.parseResponse(
            ProviderType.GEMINI,
            """{"candidates":[{"content":{"parts":[{"text":"Você encontra um cálice."}]},"finishReason":"STOP"}],"usageMetadata":{"promptTokenCount":120,"candidatesTokenCount":30,"cachedContentTokenCount":40}}""",
        )
        assertTrue(parsed is ParsedProviderBody.Success)
        val ok = parsed as ParsedProviderBody.Success
        assertEquals("Você encontra um cálice.", ok.text)
        assertEquals(40, ok.cachedTokens)
    }

    @Test
    fun `claude merges consecutive same-role turns and attaches cache_control`() {
        val caps = CapabilityMatrix.resolve(ProviderType.CLAUDE, "claude-sonnet-4-20250514")
        val nonAlternating = sampleRequest(
            history = listOf(
                ChatTurnMessage("user", "Olho ao redor."),
                ChatTurnMessage("user", "Pego a tocha."),
            )
        )
        val req = codec.buildRequest(
            providerType = ProviderType.CLAUDE,
            baseUrl = ProviderType.CLAUDE.defaultBaseUrl,
            apiKey = "sk-ant-123",
            modelId = "claude-sonnet-4-20250514",
            request = nonAlternating,
            capabilities = caps,
        )
        assertEquals("sk-ant-123", req.headers["x-api-key"])
        assertTrue(req.jsonBody.contains("\"cache_control\":{\"type\":\"ephemeral\"}"))
        val userCount = Regex(""""role":"user"""").findAll(req.jsonBody).count()
        assertEquals(1, userCount)

        val parsed = codec.parseResponse(
            ProviderType.CLAUDE,
            """{"content":[{"type":"text","text":"A chama revela runas."}],"stop_reason":"end_turn","usage":{"input_tokens":150,"output_tokens":25,"cache_read_input_tokens":80}}""",
        )
        assertTrue(parsed is ParsedProviderBody.Success)
        assertEquals(80, (parsed as ParsedProviderBody.Success).cachedTokens)
    }

    @Test
    fun `reasoning models omit temperature and fold system prompt when unsupported`() {
        val caps = CapabilityMatrix.resolve(ProviderType.OPENAI, "o1-mini")
        assertFalse(caps.supportsTemperature)
        assertFalse(caps.supportsSystemRole)

        val req = codec.buildRequest(
            providerType = ProviderType.OPENAI,
            baseUrl = ProviderType.OPENAI.defaultBaseUrl,
            apiKey = "sk-openai",
            modelId = "o1-mini",
            request = sampleRequest(emptyList()),
            capabilities = caps,
        )
        assertFalse(req.jsonBody.contains("\"temperature\""))
        assertTrue(req.jsonBody.contains("\"max_completion_tokens\""))
        assertFalse(req.jsonBody.contains("\"role\":\"system\""))
        assertTrue(req.jsonBody.contains("SYSTEM_PREFIX_ESTAVEL"))
    }
}
