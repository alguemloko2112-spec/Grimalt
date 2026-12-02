package com.example.domain.llm

import java.io.IOException
import java.net.SocketTimeoutException

sealed class ProviderFailure {
    data class RateLimited(val retryAfterMs: Long, val detail: String) : ProviderFailure()
    data class Unauthorized(val httpCode: Int, val detail: String) : ProviderFailure()
    data class ContextTooLarge(val detail: String) : ProviderFailure()
    data class ContentBlocked(val detail: String) : ProviderFailure()
    data class Transient(val httpCode: Int?, val isTimeout: Boolean, val detail: String) : ProviderFailure()
    data class FatalClientError(val httpCode: Int, val detail: String) : ProviderFailure()
}

object ProviderErrorClassifier {

    private val contextOverflowKeywords = listOf(
        "context_length_exceeded",
        "maximum context length",
        "too many tokens",
        "exceeds the maximum",
        "prompt is too long",
        "input token count",
        "token limit",
    )

    private val contentBlockKeywords = listOf(
        "content_filter",
        "safety",
        "policy violation",
        "blocked",
        "prohibited_content",
    )

    private val jsonMessageRegex = Regex(""""message"\s*:\s*"([^"\\]*(?:\\.[^"\\]*)*)"""")

    fun classifyHttpError(
        httpCode: Int,
        responseBody: String,
        retryAfterHeader: String?,
        consecutiveRateLimits: Int,
    ): ProviderFailure {
        val lower = responseBody.lowercase()
        val serverMessage = extractServerMessage(responseBody)
        return when (httpCode) {
            429 -> {
                val parsedRetryAfterSec = retryAfterHeader?.trim()?.toLongOrNull()
                val delayMs = if (parsedRetryAfterSec != null && parsedRetryAfterSec > 0L) {
                    parsedRetryAfterSec * 1_000L
                } else {
                    val shift = consecutiveRateLimits.coerceIn(0, 4)
                    30_000L * (1L shl shift)
                }
                val suffix = serverMessage?.let { " ($it)" }.orEmpty()
                ProviderFailure.RateLimited(delayMs, "HTTP 429: Limite de requisições/cota$suffix.")
            }
            401, 403 -> {
                val suffix = serverMessage?.let { " ($it)" }.orEmpty()
                ProviderFailure.Unauthorized(httpCode, "HTTP $httpCode: Chave inválida ou sem permissão$suffix.")
            }
            404 -> {
                val suffix = serverMessage?.let { " ($it)" }.orEmpty()
                ProviderFailure.FatalClientError(
                    httpCode = 404,
                    detail = "HTTP 404: Modelo ou endpoint não encontrado$suffix. Confira o ID do modelo em Config.",
                )
            }
            400, 413, 422 -> {
                if (contextOverflowKeywords.any { lower.contains(it) }) {
                    ProviderFailure.ContextTooLarge("HTTP $httpCode: Contexto excedeu a janela do modelo.")
                } else if (contentBlockKeywords.any { lower.contains(it) }) {
                    ProviderFailure.ContentBlocked("HTTP $httpCode: Conteúdo bloqueado pelo provedor.")
                } else {
                    ProviderFailure.FatalClientError(httpCode, "HTTP $httpCode: ${serverMessage ?: responseBody.take(180)}")
                }
            }
            503 -> {
                val suffix = serverMessage?.let { " ($it)" }.orEmpty()
                ProviderFailure.Transient(
                    httpCode = 503,
                    isTimeout = false,
                    detail = "HTTP 503: Modelo temporariamente sobrecarregado no provedor$suffix. Aguarde alguns segundos ou troque para 'gemini-2.5-flash' em Config.",
                )
            }
            in 500..599, 408 -> {
                val suffix = serverMessage?.let { " ($it)" }.orEmpty()
                ProviderFailure.Transient(
                    httpCode = httpCode,
                    isTimeout = httpCode == 408 || httpCode == 504,
                    detail = "HTTP $httpCode: Erro temporário do servidor$suffix.",
                )
            }
            else -> ProviderFailure.Transient(httpCode, false, "HTTP $httpCode: ${serverMessage ?: responseBody.take(140)}")
        }
    }

    private fun extractServerMessage(responseBody: String): String? {
        val match = jsonMessageRegex.find(responseBody)?.groupValues?.getOrNull(1)
        val raw = (match ?: responseBody).replace("\\n", " ").replace("\\\"", "\"").trim()
        return raw.takeIf { it.isNotBlank() }?.take(140)
    }

    fun classifyException(error: Throwable): ProviderFailure {
        val isTimeout = error is SocketTimeoutException ||
            (error.message?.contains("timeout", ignoreCase = true) == true)
        return ProviderFailure.Transient(
            httpCode = null,
            isTimeout = isTimeout,
            detail = if (error is IOException) {
                if (isTimeout) "Tempo limite esgotado na conexão." else "Falha de rede: ${error.message ?: "IOException"}"
            } else {
                error.message ?: error::class.java.simpleName
            },
        )
    }
}
