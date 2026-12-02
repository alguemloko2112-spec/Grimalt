package com.example.domain.llm

data class ModelCapabilities(
    val maxContextTokens: Int,
    val maxOutputTokens: Int,
    val supportsSystemRole: Boolean,
    val supportsJsonMode: Boolean,
    val supportsStreaming: Boolean,
    val supportsTemperature: Boolean,
    val supportsPromptCacheControl: Boolean,
    val inputCostPer1MTokensUsd: Double,
    val outputCostPer1MTokensUsd: Double,
)

object CapabilityMatrix {

    fun resolve(providerType: ProviderType, modelId: String): ModelCapabilities {
        val m = modelId.lowercase().trim()

        val isReasoningModel = m.startsWith("o1") ||
            m.startsWith("o3") ||
            m.startsWith("o4") ||
            m.contains("deepseek-reasoner") ||
            m.contains("-r1") ||
            m.contains("qwq")

        return when (providerType) {
            ProviderType.OPENAI -> ModelCapabilities(
                maxContextTokens = 128_000,
                maxOutputTokens = 4_096,
                supportsSystemRole = !m.startsWith("o1-mini") && !m.startsWith("o1-preview"),
                supportsJsonMode = !isReasoningModel,
                supportsStreaming = true,
                supportsTemperature = !isReasoningModel,
                supportsPromptCacheControl = false,
                inputCostPer1MTokensUsd = if (m.contains("mini")) 0.15 else 2.50,
                outputCostPer1MTokensUsd = if (m.contains("mini")) 0.60 else 10.00,
            )
            ProviderType.GEMINI -> ModelCapabilities(
                maxContextTokens = 1_000_000,
                maxOutputTokens = 8_192,
                supportsSystemRole = true,
                supportsJsonMode = true,
                supportsStreaming = true,
                supportsTemperature = true,
                supportsPromptCacheControl = false,
                inputCostPer1MTokensUsd = if (m.contains("flash")) 0.15 else 1.25,
                outputCostPer1MTokensUsd = if (m.contains("flash")) 0.60 else 5.00,
            )
            ProviderType.CLAUDE -> ModelCapabilities(
                maxContextTokens = 200_000,
                maxOutputTokens = 4_096,
                supportsSystemRole = true,
                supportsJsonMode = false,
                supportsStreaming = true,
                supportsTemperature = !m.contains("thinking"),
                supportsPromptCacheControl = true,
                inputCostPer1MTokensUsd = if (m.contains("haiku")) 0.80 else 3.00,
                outputCostPer1MTokensUsd = if (m.contains("haiku")) 4.00 else 15.00,
            )
            ProviderType.GROQ -> ModelCapabilities(
                maxContextTokens = 128_000,
                maxOutputTokens = 4_096,
                supportsSystemRole = true,
                supportsJsonMode = !isReasoningModel,
                supportsStreaming = true,
                supportsTemperature = !isReasoningModel,
                supportsPromptCacheControl = false,
                inputCostPer1MTokensUsd = if (m.contains("8b")) 0.05 else 0.59,
                outputCostPer1MTokensUsd = if (m.contains("8b")) 0.08 else 0.79,
            )
            ProviderType.OPENROUTER -> ModelCapabilities(
                maxContextTokens = 128_000,
                maxOutputTokens = 4_096,
                supportsSystemRole = true,
                supportsJsonMode = !isReasoningModel && !m.contains("claude"),
                supportsStreaming = true,
                supportsTemperature = !isReasoningModel,
                supportsPromptCacheControl = m.contains("claude"),
                inputCostPer1MTokensUsd = 1.50,
                outputCostPer1MTokensUsd = 6.00,
            )
            ProviderType.DEEPSEEK -> ModelCapabilities(
                maxContextTokens = 64_000,
                maxOutputTokens = 4_096,
                supportsSystemRole = true,
                supportsJsonMode = !isReasoningModel,
                supportsStreaming = true,
                supportsTemperature = !isReasoningModel,
                supportsPromptCacheControl = false,
                inputCostPer1MTokensUsd = if (isReasoningModel) 0.55 else 0.27,
                outputCostPer1MTokensUsd = if (isReasoningModel) 2.19 else 1.10,
            )
            ProviderType.XAI -> ModelCapabilities(
                maxContextTokens = 131_072,
                maxOutputTokens = 4_096,
                supportsSystemRole = true,
                supportsJsonMode = !isReasoningModel,
                supportsStreaming = true,
                supportsTemperature = !isReasoningModel,
                supportsPromptCacheControl = false,
                inputCostPer1MTokensUsd = if (m.contains("mini")) 0.30 else 3.00,
                outputCostPer1MTokensUsd = if (m.contains("mini")) 0.50 else 15.00,
            )
            ProviderType.OPENAI_COMPATIBLE -> ModelCapabilities(
                maxContextTokens = 32_768,
                maxOutputTokens = 2_048,
                supportsSystemRole = !isReasoningModel,
                supportsJsonMode = false,
                supportsStreaming = true,
                supportsTemperature = !isReasoningModel,
                supportsPromptCacheControl = false,
                inputCostPer1MTokensUsd = 0.0,
                outputCostPer1MTokensUsd = 0.0,
            )
        }
    }

    fun estimateCostUsd(
        capabilities: ModelCapabilities,
        promptTokens: Int,
        completionTokens: Int,
        cachedTokens: Int = 0,
    ): Double {
        val uncachedPrompt = (promptTokens - cachedTokens).coerceAtLeast(0)
        val cachedDiscounted = cachedTokens.coerceAtLeast(0) * 0.25
        val inputCost = ((uncachedPrompt + cachedDiscounted) / 1_000_000.0) * capabilities.inputCostPer1MTokensUsd
        val outputCost = (completionTokens.coerceAtLeast(0) / 1_000_000.0) * capabilities.outputCostPer1MTokensUsd
        return inputCost + outputCost
    }
}
