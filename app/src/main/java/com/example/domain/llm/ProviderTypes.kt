package com.example.domain.llm

enum class ProviderType(
    val displayName: String,
    val defaultBaseUrl: String,
    val defaultNarrationModel: String,
    val defaultMaintenanceModel: String,
    val recommendedModels: List<String> = emptyList(),
) {
    OPENAI(
        displayName = "OpenAI",
        defaultBaseUrl = "https://api.openai.com/v1",
        defaultNarrationModel = "gpt-4o",
        defaultMaintenanceModel = "gpt-4o-mini",
        recommendedModels = listOf("gpt-4o", "gpt-4o-mini", "gpt-4.1-mini"),
    ),
    GEMINI(
        displayName = "Google Gemini",
        defaultBaseUrl = "https://generativelanguage.googleapis.com/v1beta",
        defaultNarrationModel = "gemini-2.5-flash",
        defaultMaintenanceModel = "gemini-2.5-flash-lite",
        recommendedModels = listOf("gemini-2.5-flash", "gemini-2.5-flash-lite", "gemini-2.5-pro", "gemini-2.0-flash"),
    ),
    CLAUDE(
        displayName = "Anthropic Claude",
        defaultBaseUrl = "https://api.anthropic.com/v1",
        defaultNarrationModel = "claude-sonnet-4-20250514",
        defaultMaintenanceModel = "claude-3-5-haiku-latest",
        recommendedModels = listOf("claude-sonnet-4-20250514", "claude-3-5-haiku-latest"),
    ),
    GROQ(
        displayName = "Groq",
        defaultBaseUrl = "https://api.groq.com/openai/v1",
        defaultNarrationModel = "llama-3.3-70b-versatile",
        defaultMaintenanceModel = "llama-3.1-8b-instant",
        recommendedModels = listOf("llama-3.3-70b-versatile", "llama-3.1-8b-instant"),
    ),
    OPENROUTER(
        displayName = "OpenRouter",
        defaultBaseUrl = "https://openrouter.ai/api/v1",
        defaultNarrationModel = "google/gemini-2.5-flash",
        defaultMaintenanceModel = "google/gemini-2.5-flash",
        recommendedModels = listOf("google/gemini-2.5-flash", "anthropic/claude-sonnet-4", "deepseek/deepseek-chat-v3-0324:free"),
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultBaseUrl = "https://api.deepseek.com/v1",
        defaultNarrationModel = "deepseek-chat",
        defaultMaintenanceModel = "deepseek-chat",
        recommendedModels = listOf("deepseek-chat", "deepseek-reasoner"),
    ),
    XAI(
        displayName = "xAI Grok",
        defaultBaseUrl = "https://api.x.ai/v1",
        defaultNarrationModel = "grok-3",
        defaultMaintenanceModel = "grok-3-mini",
        recommendedModels = listOf("grok-3", "grok-3-mini"),
    ),
    OPENAI_COMPATIBLE(
        displayName = "Compatível OpenAI / Ollama",
        defaultBaseUrl = "http://localhost:11434/v1",
        defaultNarrationModel = "llama3.1:8b",
        defaultMaintenanceModel = "llama3.2:3b",
        recommendedModels = listOf("llama3.1:8b", "llama3.2:3b", "qwen2.5:7b"),
    ),
}

enum class TaskRole(val usesMaintenanceList: Boolean) {
    NARRATION(false),
    OUTCOME(false),
    SESSION_ZERO(false),
    INTERVAL_SIM(false),
    REPAIR(true),
    SCRIBE(true),
    SUMMARY(true),
    FACT_EXTRACT(true),
    AUDITOR(true),
    TABLE_GEN(true),
}

data class ChatTurnMessage(
    val role: String,
    val content: String,
)

data class LlmRequestPayload(
    val taskRole: TaskRole,
    val systemPromptPrefix: String,
    val dynamicMemoryContext: String,
    val historyMessages: List<ChatTurnMessage>,
    val userPrompt: String,
    val maxOutputTokens: Int = 800,
    val temperature: Double = 0.75,
    val preferJsonMode: Boolean = false,
)

data class LlmResponse(
    val text: String,
    val providerId: String,
    val providerType: ProviderType,
    val modelId: String,
    val keyAlias: String,
    val promptTokens: Int,
    val completionTokens: Int,
    val cachedTokens: Int,
    val latencyMs: Long,
    val estimatedCostUsd: Double,
)
