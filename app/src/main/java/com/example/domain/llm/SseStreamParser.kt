package com.example.domain.llm

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

data class SseLineDelta(
    val textDelta: String = "",
    val promptTokens: Int = 0,
    val completionTokens: Int = 0,
    val cachedTokens: Int = 0,
    val isDone: Boolean = false,
    val blockedReason: String? = null,
)

class SseStreamParser(
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    @Suppress("UNCHECKED_CAST")
    fun parseDataLine(providerType: ProviderType, rawLine: String): SseLineDelta? {
        val trimmed = rawLine.trim()
        if (!trimmed.startsWith("data:")) return null
        val payload = trimmed.removePrefix("data:").trim()
        if (payload.isEmpty()) return null
        if (payload == "[DONE]") return SseLineDelta(isDone = true)

        val root = try {
            mapAdapter.fromJson(payload)
        } catch (_: Throwable) {
            return null
        } ?: return null

        return when (providerType) {
            ProviderType.GEMINI -> parseGeminiChunk(root)
            ProviderType.CLAUDE -> parseClaudeChunk(root)
            else -> parseOpenAiChunk(root)
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseOpenAiChunk(root: Map<String, Any?>): SseLineDelta {
        val usage = root["usage"] as? Map<String, Any?>
        val promptTokens = usage?.get("prompt_tokens").asInt()
        val completionTokens = usage?.get("completion_tokens").asInt()
        val details = usage?.get("prompt_tokens_details") as? Map<String, Any?>
        val cachedTokens = details?.get("cached_tokens").asInt()

        val choices = root["choices"] as? List<Map<String, Any?>>
        val first = choices?.firstOrNull()
        val finishReason = first?.get("finish_reason")?.toString()?.lowercase()
        if (finishReason == "content_filter") {
            return SseLineDelta(blockedReason = "Resposta bloqueada pelo filtro de conteúdo.")
        }
        val delta = first?.get("delta") as? Map<String, Any?>
        val text = delta?.get("content")?.toString().orEmpty()
        return SseLineDelta(
            textDelta = text,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            cachedTokens = cachedTokens,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseGeminiChunk(root: Map<String, Any?>): SseLineDelta {
        val candidates = root["candidates"] as? List<Map<String, Any?>>
        val first = candidates?.firstOrNull()
        val finishReason = first?.get("finishReason")?.toString()?.uppercase()
        if (finishReason in setOf("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII")) {
            return SseLineDelta(blockedReason = "Gemini bloqueou a saída: $finishReason")
        }
        val content = first?.get("content") as? Map<String, Any?>
        val parts = content?.get("parts") as? List<Map<String, Any?>>
        val text = parts.orEmpty().mapNotNull { it["text"]?.toString() }.joinToString("")

        val usage = root["usageMetadata"] as? Map<String, Any?>
        return SseLineDelta(
            textDelta = text,
            promptTokens = usage?.get("promptTokenCount").asInt(),
            completionTokens = usage?.get("candidatesTokenCount").asInt(),
            cachedTokens = usage?.get("cachedContentTokenCount").asInt(),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseClaudeChunk(root: Map<String, Any?>): SseLineDelta {
        return when (root["type"]?.toString()) {
            "message_start" -> {
                val msg = root["message"] as? Map<String, Any?>
                val usage = msg?.get("usage") as? Map<String, Any?>
                SseLineDelta(
                    promptTokens = usage?.get("input_tokens").asInt(),
                    cachedTokens = usage?.get("cache_read_input_tokens").asInt(),
                )
            }
            "content_block_delta" -> {
                val delta = root["delta"] as? Map<String, Any?>
                val text = delta?.get("text")?.toString().orEmpty()
                SseLineDelta(textDelta = text)
            }
            "message_delta" -> {
                val usage = root["usage"] as? Map<String, Any?>
                SseLineDelta(completionTokens = usage?.get("output_tokens").asInt())
            }
            "message_stop" -> SseLineDelta(isDone = true)
            else -> SseLineDelta()
        }
    }

    private fun Any?.asInt(): Int = when (this) {
        is Number -> this.toInt()
        is String -> this.toIntOrNull() ?: 0
        else -> 0
    }
}
