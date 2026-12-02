package com.example.domain.llm

import com.example.domain.context.TokenEstimator
import kotlinx.coroutines.delay
import java.util.UUID

data class RoutableProviderKey(
    val id: String,
    val providerType: ProviderType,
    val label: String,
    val baseUrl: String,
    val allowLocalHttp: Boolean,
    val apiKeyPlaintext: String,
    val modelId: String,
    val narrationPriority: Int,
    val maintenancePriority: Int,
    val isEnabled: Boolean,
    val cooldownUntilEpochMs: Long,
    val consecutiveFailures: Int,
)

data class RouterCallLogEntry(
    val id: String,
    val campaignId: String?,
    val sessionId: String?,
    val turnId: String?,
    val taskRole: TaskRole,
    val providerId: String,
    val modelId: String,
    val keyAlias: String,
    val promptTokensEstimated: Int,
    val promptTokensActual: Int,
    val completionTokensActual: Int,
    val cachedTokensActual: Int,
    val latencyMs: Long,
    val estimatedCostUsd: Double,
    val status: String,
    val errorDetail: String?,
    val createdAtEpochMs: Long,
)

interface ProviderKeyStore {
    suspend fun listKeysForTask(taskRole: TaskRole): List<RoutableProviderKey>
    suspend fun markCooldown(keyId: String, cooldownUntilEpochMs: Long, consecutiveFailures: Int)
    suspend fun disableKey(keyId: String, reasonPtBr: String)
    suspend fun resetHealth(keyId: String)
    suspend fun recordCallLog(entry: RouterCallLogEntry)
}

sealed class RouterOutcome {
    data class Success(val response: LlmResponse) : RouterOutcome()
    data class AllFailed(
        val warnings: List<String>,
        val lastErrorPtBr: String,
        val shouldQueuePendingAction: Boolean = true,
    ) : RouterOutcome()
}

class ProviderRouter(
    private val keyStore: ProviderKeyStore,
    private val transport: LlmTransport,
    private val payloadCodec: ProviderPayloadCodec = ProviderPayloadCodec(),
    private val tokenEstimator: TokenEstimator = TokenEstimator(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val retryDelayMs: Long = 1_200L,
) {
    suspend fun execute(
        campaignId: String?,
        sessionId: String?,
        turnId: String?,
        taskRole: TaskRole,
        onStreamDelta: ((String) -> Unit)? = null,
        requestBuilder: (capabilities: ModelCapabilities, shrinkFactor: Double) -> LlmRequestPayload,
    ): RouterOutcome {
        val now = clockMs()
        val allCandidates = keyStore.listKeysForTask(taskRole)
            .filter { it.isEnabled }
            .sortedBy { if (taskRole.usesMaintenanceList) it.maintenancePriority else it.narrationPriority }

        if (allCandidates.isEmpty()) {
            return RouterOutcome.AllFailed(
                warnings = emptyList(),
                lastErrorPtBr = "Nenhuma chave de IA ativa configurada.",
                shouldQueuePendingAction = true,
            )
        }

        val nonCooling = allCandidates.filter { it.cooldownUntilEpochMs <= now }
        val readyKeys = if (nonCooling.isNotEmpty()) {
            nonCooling
        } else if (allCandidates.size == 1 && (allCandidates.first().cooldownUntilEpochMs - now) <= 15_000L) {
            allCandidates
        } else {
            return RouterOutcome.AllFailed(
                warnings = listOf("Todas as chaves estão em descanso temporário (cooldown)."),
                lastErrorPtBr = "Todos os provedores estão temporariamente indisponíveis.",
                shouldQueuePendingAction = true,
            )
        }

        val warnings = mutableListOf<String>()
        var lastError = "Falha desconhecida ao chamar provedor."

        for (key in readyKeys) {
            val capabilities = CapabilityMatrix.resolve(key.providerType, key.modelId)
            var shrinkFactor = 1.0
            var transientRetries = 0
            var contextShrinkAttempted = false
            var fallbackToNonStream = false

            while (true) {
                val request = requestBuilder(capabilities, shrinkFactor)
                val useStream = onStreamDelta != null && !fallbackToNonStream
                val prepared = payloadCodec.buildRequest(
                    providerType = key.providerType,
                    baseUrl = key.baseUrl,
                    apiKey = key.apiKeyPlaintext,
                    modelId = key.modelId,
                    request = request,
                    capabilities = capabilities,
                    stream = useStream,
                )
                val promptCharCount = prepared.jsonBody.length
                val estimatedPromptTokens = tokenEstimator.estimate(
                    request.systemPromptPrefix + request.dynamicMemoryContext + request.userPrompt
                )
                val startMs = clockMs()

                val streamedResult = try {
                    if (useStream) {
                        Result.success(
                            transport.postJsonStream(
                                request = prepared,
                                providerType = key.providerType,
                                allowLocalHttp = key.allowLocalHttp,
                                onTextDelta = onStreamDelta!!,
                            )
                        )
                    } else {
                        val plain = transport.postJson(prepared, key.allowLocalHttp)
                        Result.success(
                            StreamedTransportResponse(
                                code = plain.code,
                                rawBody = plain.body,
                                parsedBody = null,
                                retryAfterHeader = plain.retryAfterHeader,
                            )
                        )
                    }
                } catch (sec: SecurityException) {
                    Result.failure(sec)
                } catch (t: Throwable) {
                    Result.failure(t)
                }

                val latency = (clockMs() - startMs).coerceAtLeast(1L)

                if (streamedResult.isFailure) {
                    val err = streamedResult.exceptionOrNull()!!
                    if (err is SecurityException) {
                        val msg = err.message ?: "URL bloqueada pela política HTTPS."
                        warnings += "${key.label}: $msg"
                        lastError = msg
                        keyStore.disableKey(key.id, msg)
                        logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, "HTTP_ERROR", msg)
                        break
                    }
                    val classified = ProviderErrorClassifier.classifyException(err) as ProviderFailure.Transient
                    lastError = classified.detail
                    val status = if (classified.isTimeout) "TIMEOUT" else "HTTP_ERROR"
                    logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, status, classified.detail)
                    if (transientRetries < 1) {
                        transientRetries++
                        fallbackToNonStream = true
                        if (retryDelayMs > 0L) delay(retryDelayMs)
                        continue
                    }
                    tripTransientFailure(key, clockMs())
                    warnings += "${key.label}: ${classified.detail}"
                    break
                }

                val http = streamedResult.getOrThrow()
                if (http.code !in 200..299) {
                    val failure = ProviderErrorClassifier.classifyHttpError(
                        httpCode = http.code,
                        responseBody = http.rawBody,
                        retryAfterHeader = http.retryAfterHeader,
                        consecutiveRateLimits = key.consecutiveFailures,
                    )
                    when (failure) {
                        is ProviderFailure.RateLimited -> {
                            lastError = failure.detail
                            warnings += "${key.label}: ${failure.detail}"
                            keyStore.markCooldown(key.id, clockMs() + failure.retryAfterMs, key.consecutiveFailures + 1)
                            logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, "HTTP_ERROR", failure.detail)
                            break
                        }
                        is ProviderFailure.Unauthorized -> {
                            lastError = failure.detail
                            warnings += "Chave '${key.label}' desativada: ${failure.detail}"
                            keyStore.disableKey(key.id, failure.detail)
                            logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, "HTTP_ERROR", failure.detail)
                            break
                        }
                        is ProviderFailure.ContextTooLarge -> {
                            lastError = failure.detail
                            logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, "HTTP_ERROR", failure.detail)
                            if (!contextShrinkAttempted) {
                                contextShrinkAttempted = true
                                shrinkFactor = 0.60
                                continue
                            }
                            warnings += "${key.label}: ${failure.detail}"
                            break
                        }
                        is ProviderFailure.ContentBlocked -> {
                            lastError = failure.detail
                            warnings += "${key.label}: bloqueio de conteúdo, tentando próximo provedor."
                            logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, "CONTENT_BLOCK", failure.detail)
                            break
                        }
                        is ProviderFailure.Transient -> {
                            lastError = failure.detail
                            logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, if (failure.isTimeout) "TIMEOUT" else "HTTP_ERROR", failure.detail)
                            if (transientRetries < 1) {
                                transientRetries++
                                if (useStream) fallbackToNonStream = true
                                if (retryDelayMs > 0L) delay(retryDelayMs)
                                continue
                            }
                            tripTransientFailure(key, clockMs())
                            warnings += "${key.label}: ${failure.detail}"
                            break
                        }
                        is ProviderFailure.FatalClientError -> {
                            lastError = failure.detail
                            warnings += "${key.label}: ${failure.detail}"
                            logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, "HTTP_ERROR", failure.detail)
                            break
                        }
                    }
                }

                val parsedBody = http.parsedBody ?: payloadCodec.parseResponse(key.providerType, http.rawBody)
                when (val parsed = parsedBody) {
                    is ParsedProviderBody.Success -> {
                        val actualPrompt = if (parsed.promptTokens > 0) parsed.promptTokens else estimatedPromptTokens
                        if (parsed.promptTokens > 0) {
                            tokenEstimator.calibrate(promptCharCount, parsed.promptTokens)
                        }
                        val cost = CapabilityMatrix.estimateCostUsd(
                            capabilities = capabilities,
                            promptTokens = actualPrompt,
                            completionTokens = parsed.completionTokens,
                            cachedTokens = parsed.cachedTokens,
                        )
                        keyStore.resetHealth(key.id)
                        keyStore.recordCallLog(
                            RouterCallLogEntry(
                                id = UUID.randomUUID().toString(),
                                campaignId = campaignId,
                                sessionId = sessionId,
                                turnId = turnId,
                                taskRole = taskRole,
                                providerId = key.providerType.name,
                                modelId = key.modelId,
                                keyAlias = key.label,
                                promptTokensEstimated = estimatedPromptTokens,
                                promptTokensActual = actualPrompt,
                                completionTokensActual = parsed.completionTokens,
                                cachedTokensActual = parsed.cachedTokens,
                                latencyMs = latency,
                                estimatedCostUsd = cost,
                                status = "SUCCESS",
                                errorDetail = null,
                                createdAtEpochMs = clockMs(),
                            )
                        )
                        return RouterOutcome.Success(
                            LlmResponse(
                                text = parsed.text,
                                providerId = key.providerType.name,
                                providerType = key.providerType,
                                modelId = key.modelId,
                                keyAlias = key.label,
                                promptTokens = actualPrompt,
                                completionTokens = parsed.completionTokens,
                                cachedTokens = parsed.cachedTokens,
                                latencyMs = latency,
                                estimatedCostUsd = cost,
                            )
                        )
                    }
                    is ParsedProviderBody.ContentBlocked -> {
                        lastError = parsed.reason
                        warnings += "${key.label}: ${parsed.reason}"
                        logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, "CONTENT_BLOCK", parsed.reason)
                        break
                    }
                    is ParsedProviderBody.ParseError -> {
                        lastError = parsed.reason
                        warnings += "${key.label}: ${parsed.reason}"
                        logFailure(campaignId, sessionId, turnId, taskRole, key, estimatedPromptTokens, latency, "PARSE_ERROR", parsed.reason)
                        break
                    }
                }
            }
        }

        return RouterOutcome.AllFailed(
            warnings = warnings,
            lastErrorPtBr = lastError,
            shouldQueuePendingAction = true,
        )
    }

    private suspend fun tripTransientFailure(key: RoutableProviderKey, nowMs: Long) {
        val nextFailures = key.consecutiveFailures + 1
        val cooldownMs = if (nextFailures >= 3) {
            val shift = (nextFailures - 3).coerceIn(0, 4)
            (60_000L * (1L shl shift)).coerceAtMost(900_000L)
        } else {
            10_000L
        }
        keyStore.markCooldown(key.id, nowMs + cooldownMs, nextFailures)
    }

    private suspend fun logFailure(
        campaignId: String?,
        sessionId: String?,
        turnId: String?,
        taskRole: TaskRole,
        key: RoutableProviderKey,
        estimatedTokens: Int,
        latencyMs: Long,
        status: String,
        detail: String,
    ) {
        keyStore.recordCallLog(
            RouterCallLogEntry(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                sessionId = sessionId,
                turnId = turnId,
                taskRole = taskRole,
                providerId = key.providerType.name,
                modelId = key.modelId,
                keyAlias = key.label,
                promptTokensEstimated = estimatedTokens,
                promptTokensActual = 0,
                completionTokensActual = 0,
                cachedTokensActual = 0,
                latencyMs = latencyMs,
                estimatedCostUsd = 0.0,
                status = status,
                errorDetail = detail.take(300),
                createdAtEpochMs = clockMs(),
            )
        )
    }
}
