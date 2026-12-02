package com.example.domain.llm

import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

data class HttpPreparedRequest(
    val url: String,
    val headers: Map<String, String>,
    val jsonBody: String,
)

sealed class ParsedProviderBody {
    data class Success(
        val text: String,
        val promptTokens: Int,
        val completionTokens: Int,
        val cachedTokens: Int,
    ) : ParsedProviderBody()

    data class ContentBlocked(val reason: String) : ParsedProviderBody()
    data class ParseError(val reason: String) : ParsedProviderBody()
}

class ProviderPayloadCodec(
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val mapType = Types.newParameterizedType(
        Map::class.java,
        String::class.java,
        Any::class.java,
    )
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(mapType)

    fun buildRequest(
        providerType: ProviderType,
        baseUrl: String,
        apiKey: String,
        modelId: String,
        request: LlmRequestPayload,
        capabilities: ModelCapabilities,
        stream: Boolean = false,
    ): HttpPreparedRequest {
        val cleanBase = baseUrl.trim().trimEnd('/')
        return when (providerType) {
            ProviderType.GEMINI -> buildGeminiRequest(cleanBase, apiKey, modelId, request, capabilities, stream)
            ProviderType.CLAUDE -> buildClaudeRequest(cleanBase, apiKey, modelId, request, capabilities, stream)
            else -> buildOpenAiStyleRequest(providerType, cleanBase, apiKey, modelId, request, capabilities, stream)
        }
    }

    fun parseResponse(providerType: ProviderType, responseBody: String): ParsedProviderBody {
        val root = try {
            mapAdapter.fromJson(responseBody)
        } catch (t: Throwable) {
            return ParsedProviderBody.ParseError("JSON de resposta inválido: ${t.message}")
        } ?: return ParsedProviderBody.ParseError("Corpo de resposta vazio.")

        return when (providerType) {
            ProviderType.GEMINI -> parseGeminiResponse(root)
            ProviderType.CLAUDE -> parseClaudeResponse(root)
            else -> parseOpenAiStyleResponse(root)
        }
    }

    private fun buildOpenAiStyleRequest(
        providerType: ProviderType,
        baseUrl: String,
        apiKey: String,
        modelId: String,
        request: LlmRequestPayload,
        capabilities: ModelCapabilities,
        stream: Boolean,
    ): HttpPreparedRequest {
        val messages = mutableListOf<Map<String, String>>()
        val systemFull = listOf(request.systemPromptPrefix, request.dynamicMemoryContext)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

        if (capabilities.supportsSystemRole && systemFull.isNotBlank()) {
            messages += mapOf("role" to "system", "content" to systemFull)
        }

        request.historyMessages.forEachIndexed { idx, msg ->
            val role = if (msg.role.equals("assistant", ignoreCase = true)) "assistant" else "user"
            val content = if (!capabilities.supportsSystemRole && idx == 0 && systemFull.isNotBlank()) {
                "$systemFull\n\n${msg.content}"
            } else {
                msg.content
            }
            messages += mapOf("role" to role, "content" to content)
        }

        val finalUserContent = if (!capabilities.supportsSystemRole && request.historyMessages.isEmpty() && systemFull.isNotBlank()) {
            "$systemFull\n\n${request.userPrompt}"
        } else {
            request.userPrompt
        }
        messages += mapOf("role" to "user", "content" to finalUserContent)

        val cleanModel = modelId.trim()
        val cleanKey = apiKey.trim()
        val clampedMaxOut = request.maxOutputTokens.coerceAtMost(capabilities.maxOutputTokens)
        val body = linkedMapOf<String, Any>(
            "model" to cleanModel,
            "messages" to messages,
            "stream" to stream,
        )
        if (!capabilities.supportsTemperature) {
            body["max_completion_tokens"] = clampedMaxOut
        } else {
            body["max_tokens"] = clampedMaxOut
            body["temperature"] = request.temperature
        }
        if (request.preferJsonMode && capabilities.supportsJsonMode) {
            body["response_format"] = mapOf("type" to "json_object")
        }

        val headers = linkedMapOf(
            "Content-Type" to "application/json",
        )
        if (cleanKey.isNotBlank()) {
            headers["Authorization"] = "Bearer $cleanKey"
        }
        if (providerType == ProviderType.OPENROUTER) {
            headers["HTTP-Referer"] = "https://grimorio-ia.local"
            headers["X-Title"] = "Grimorio IA"
        }

        val endpoint = if (baseUrl.endsWith("/chat/completions")) baseUrl else "$baseUrl/chat/completions"
        return HttpPreparedRequest(
            url = endpoint,
            headers = headers,
            jsonBody = mapAdapter.toJson(body),
        )
    }

    private fun buildGeminiRequest(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        request: LlmRequestPayload,
        capabilities: ModelCapabilities,
        stream: Boolean,
    ): HttpPreparedRequest {
        val systemFull = listOf(request.systemPromptPrefix, request.dynamicMemoryContext)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

        val contents = mutableListOf<Map<String, Any>>()
        for (msg in request.historyMessages) {
            val geminiRole = if (msg.role.equals("assistant", ignoreCase = true) ||
                msg.role.equals("model", ignoreCase = true)
            ) "model" else "user"
            contents += mapOf(
                "role" to geminiRole,
                "parts" to listOf(mapOf("text" to msg.content)),
            )
        }
        contents += mapOf(
            "role" to "user",
            "parts" to listOf(mapOf("text" to request.userPrompt)),
        )

        val generationConfig = linkedMapOf<String, Any>(
            "maxOutputTokens" to request.maxOutputTokens.coerceAtMost(capabilities.maxOutputTokens),
        )
        if (capabilities.supportsTemperature) {
            generationConfig["temperature"] = request.temperature
        }
        if (request.preferJsonMode && capabilities.supportsJsonMode) {
            generationConfig["responseMimeType"] = "application/json"
        }

        val body = linkedMapOf<String, Any>(
            "contents" to contents,
            "generationConfig" to generationConfig,
        )
        if (systemFull.isNotBlank()) {
            body["system_instruction"] = mapOf(
                "parts" to listOf(mapOf("text" to systemFull))
            )
        }

        val cleanModel = modelId.trim().removePrefix("models/")
        val action = if (stream) "streamGenerateContent?alt=sse" else "generateContent"
        return HttpPreparedRequest(
            url = "$baseUrl/models/$cleanModel:$action",
            headers = mapOf(
                "Content-Type" to "application/json",
                "x-goog-api-key" to apiKey.trim(),
            ),
            jsonBody = mapAdapter.toJson(body),
        )
    }

    private fun buildClaudeRequest(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        request: LlmRequestPayload,
        capabilities: ModelCapabilities,
        stream: Boolean,
    ): HttpPreparedRequest {
        val systemBlocks = mutableListOf<Map<String, Any>>()
        if (request.systemPromptPrefix.isNotBlank()) {
            val prefixBlock = linkedMapOf<String, Any>(
                "type" to "text",
                "text" to request.systemPromptPrefix,
            )
            if (capabilities.supportsPromptCacheControl) {
                prefixBlock["cache_control"] = mapOf("type" to "ephemeral")
            }
            systemBlocks += prefixBlock
        }
        if (request.dynamicMemoryContext.isNotBlank()) {
            systemBlocks += mapOf(
                "type" to "text",
                "text" to request.dynamicMemoryContext,
            )
        }

        val rawMessages = request.historyMessages + ChatTurnMessage("user", request.userPrompt)
        val mergedAlternating = mutableListOf<MutableMap<String, String>>()
        for (msg in rawMessages) {
            val normalizedRole = if (msg.role.equals("assistant", ignoreCase = true)) "assistant" else "user"
            val last = mergedAlternating.lastOrNull()
            if (last == null) {
                if (normalizedRole == "assistant") {
                    mergedAlternating += mutableMapOf("role" to "user", "content" to "(Início da cena)")
                }
                mergedAlternating += mutableMapOf("role" to normalizedRole, "content" to msg.content)
            } else if (last["role"] == normalizedRole) {
                last["content"] = "${last["content"]}\n\n${msg.content}"
            } else {
                mergedAlternating += mutableMapOf("role" to normalizedRole, "content" to msg.content)
            }
        }

        val body = linkedMapOf<String, Any>(
            "model" to modelId.trim(),
            "max_tokens" to request.maxOutputTokens.coerceAtMost(capabilities.maxOutputTokens),
            "messages" to mergedAlternating,
            "stream" to stream,
        )
        if (systemBlocks.isNotEmpty()) {
            body["system"] = systemBlocks
        }
        if (capabilities.supportsTemperature) {
            body["temperature"] = request.temperature
        }

        val endpoint = if (baseUrl.endsWith("/messages")) baseUrl else "$baseUrl/messages"
        return HttpPreparedRequest(
            url = endpoint,
            headers = mapOf(
                "Content-Type" to "application/json",
                "x-api-key" to apiKey.trim(),
                "anthropic-version" to "2023-06-01",
            ),
            jsonBody = mapAdapter.toJson(body),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseOpenAiStyleResponse(root: Map<String, Any?>): ParsedProviderBody {
        val choices = root["choices"] as? List<Map<String, Any?>>
            ?: return ParsedProviderBody.ParseError("Campo 'choices' ausente na resposta.")
        val first = choices.firstOrNull()
            ?: return ParsedProviderBody.ParseError("Lista 'choices' vazia.")

        val finishReason = first["finish_reason"]?.toString()?.lowercase()
        if (finishReason == "content_filter") {
            return ParsedProviderBody.ContentBlocked("Resposta bloqueada pelo filtro de conteúdo do provedor.")
        }

        val message = first["message"] as? Map<String, Any?>
            ?: return ParsedProviderBody.ParseError("Campo 'message' ausente em choice.")
        val refusal = message["refusal"]?.toString()
        if (!refusal.isNullOrBlank()) {
            return ParsedProviderBody.ContentBlocked(refusal)
        }
        val content = message["content"]?.toString().orEmpty()
        if (content.isBlank()) {
            return ParsedProviderBody.ParseError("Conteúdo de texto vazio retornado pelo modelo.")
        }

        val usage = root["usage"] as? Map<String, Any?>
        val promptTokens = usage?.get("prompt_tokens").asInt()
        val completionTokens = usage?.get("completion_tokens").asInt()
        val promptDetails = usage?.get("prompt_tokens_details") as? Map<String, Any?>
        val cachedTokens = promptDetails?.get("cached_tokens").asInt()
            .takeIf { it > 0 } ?: usage?.get("prompt_cache_hit_tokens").asInt()

        return ParsedProviderBody.Success(
            text = content,
            promptTokens = promptTokens,
            completionTokens = completionTokens,
            cachedTokens = cachedTokens,
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseGeminiResponse(root: Map<String, Any?>): ParsedProviderBody {
        val promptFeedback = root["promptFeedback"] as? Map<String, Any?>
        val blockReason = promptFeedback?.get("blockReason")?.toString()
        if (!blockReason.isNullOrBlank()) {
            return ParsedProviderBody.ContentBlocked("Gemini bloqueou o prompt: $blockReason")
        }

        val candidates = root["candidates"] as? List<Map<String, Any?>>
            ?: return ParsedProviderBody.ParseError("Campo 'candidates' ausente na resposta Gemini.")
        val first = candidates.firstOrNull()
            ?: return ParsedProviderBody.ParseError("Lista 'candidates' vazia.")

        val finishReason = first["finishReason"]?.toString()?.uppercase()
        if (finishReason in setOf("SAFETY", "RECITATION", "BLOCKLIST", "PROHIBITED_CONTENT", "SPII")) {
            return ParsedProviderBody.ContentBlocked("Gemini bloqueou a saída: $finishReason")
        }

        val content = first["content"] as? Map<String, Any?>
        val parts = content?.get("parts") as? List<Map<String, Any?>>
        val text = parts.orEmpty()
            .mapNotNull { it["text"]?.toString() }
            .joinToString("")
        if (text.isBlank()) {
            return ParsedProviderBody.ParseError("Nenhum texto retornado em candidates[0].content.parts.")
        }

        val usage = root["usageMetadata"] as? Map<String, Any?>
        return ParsedProviderBody.Success(
            text = text,
            promptTokens = usage?.get("promptTokenCount").asInt(),
            completionTokens = usage?.get("candidatesTokenCount").asInt(),
            cachedTokens = usage?.get("cachedContentTokenCount").asInt(),
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseClaudeResponse(root: Map<String, Any?>): ParsedProviderBody {
        val stopReason = root["stop_reason"]?.toString()?.lowercase()
        if (stopReason == "refusal") {
            return ParsedProviderBody.ContentBlocked("Claude recusou gerar a resposta.")
        }

        val contentBlocks = root["content"] as? List<Map<String, Any?>>
            ?: return ParsedProviderBody.ParseError("Campo 'content' ausente na resposta Claude.")
        val text = contentBlocks
            .filter { it["type"]?.toString() == "text" }
            .mapNotNull { it["text"]?.toString() }
            .joinToString("")
        if (text.isBlank()) {
            return ParsedProviderBody.ParseError("Nenhum bloco de texto retornado pelo Claude.")
        }

        val usage = root["usage"] as? Map<String, Any?>
        return ParsedProviderBody.Success(
            text = text,
            promptTokens = usage?.get("input_tokens").asInt(),
            completionTokens = usage?.get("output_tokens").asInt(),
            cachedTokens = usage?.get("cache_read_input_tokens").asInt(),
        )
    }

    private fun Any?.asInt(): Int = when (this) {
        is Number -> this.toInt()
        is String -> this.toIntOrNull() ?: 0
        else -> 0
    }
}
