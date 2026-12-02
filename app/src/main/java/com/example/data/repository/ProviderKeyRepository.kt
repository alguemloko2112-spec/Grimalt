package com.example.data.repository

import com.example.data.db.dao.ProviderDao
import com.example.data.db.entities.LlmCallLogEntity
import com.example.data.db.entities.ProviderKeyEntity
import com.example.data.security.EncryptedSecret
import com.example.data.security.SecretVault
import com.example.domain.llm.ProviderKeyStore
import com.example.domain.llm.ProviderType
import com.example.domain.llm.ProviderUrlPolicy
import com.example.domain.llm.RoutableProviderKey
import com.example.domain.llm.RouterCallLogEntry
import com.example.domain.llm.TaskRole
import com.example.domain.llm.UrlValidationResult
import kotlinx.coroutines.flow.Flow
import java.util.UUID

class ProviderKeyRepository(
    private val providerDao: ProviderDao,
    private val vault: SecretVault,
) : ProviderKeyStore {

    fun observeAllKeys(): Flow<List<ProviderKeyEntity>> = providerDao.observeProviderKeys()

    fun observeCallLogs(limit: Int = 100): Flow<List<LlmCallLogEntity>> = providerDao.observeCallLogs(limit)

    suspend fun saveKey(
        id: String = UUID.randomUUID().toString(),
        providerType: ProviderType,
        label: String,
        baseUrl: String,
        allowLocalHttp: Boolean,
        plaintextApiKey: String,
        modelId: String,
        narrationPriority: Int,
        maintenancePriority: Int,
    ): Result<ProviderKeyEntity> {
        val urlCheck = ProviderUrlPolicy.validate(baseUrl, allowLocalHttp)
        if (urlCheck is UrlValidationResult.Rejected) {
            return Result.failure(IllegalArgumentException(urlCheck.reasonPtBr))
        }
        val normalizedUrl = (urlCheck as UrlValidationResult.Valid).normalizedBaseUrl
        val trimmedKey = plaintextApiKey.trim()
        val trimmedModel = modelId.trim()
        val trimmedLabel = label.trim()
        val encrypted = vault.encrypt(trimmedKey)
        val entity = ProviderKeyEntity(
            id = id,
            providerType = providerType.name,
            label = trimmedLabel.ifBlank { providerType.displayName },
            baseUrl = normalizedUrl,
            allowLocalHttp = allowLocalHttp,
            encryptedApiKeyB64 = encrypted.ciphertextB64,
            ivB64 = encrypted.ivB64,
            defaultModelId = trimmedModel.ifBlank { providerType.defaultNarrationModel },
            narrationPriority = narrationPriority,
            maintenancePriority = maintenancePriority,
            isEnabled = true,
            disabledReason = null,
            cooldownUntilEpochMs = 0L,
            consecutiveFailures = 0,
            createdAtEpochMs = System.currentTimeMillis(),
        )
        providerDao.upsertProviderKey(entity)
        return Result.success(entity)
    }

    suspend fun deleteKey(id: String) {
        providerDao.deleteProviderKey(id)
    }

    suspend fun setKeyEnabled(id: String, enabled: Boolean) {
        val existing = providerDao.getProviderKey(id) ?: return
        providerDao.upsertProviderKey(
            existing.copy(
                isEnabled = enabled,
                disabledReason = if (enabled) null else existing.disabledReason,
                cooldownUntilEpochMs = if (enabled) 0L else existing.cooldownUntilEpochMs,
                consecutiveFailures = if (enabled) 0 else existing.consecutiveFailures,
            )
        )
    }

    suspend fun updateKeyPriorities(
        id: String,
        narrationPriority: Int,
        maintenancePriority: Int,
    ) {
        val existing = providerDao.getProviderKey(id) ?: return
        providerDao.upsertProviderKey(
            existing.copy(
                narrationPriority = narrationPriority.coerceAtLeast(1),
                maintenancePriority = maintenancePriority.coerceAtLeast(1),
            )
        )
    }

    suspend fun updateKeyModel(id: String, modelId: String) {
        val trimmed = modelId.trim()
        if (trimmed.isBlank()) return
        val existing = providerDao.getProviderKey(id) ?: return
        providerDao.upsertProviderKey(
            existing.copy(
                defaultModelId = trimmed,
                cooldownUntilEpochMs = 0L,
                consecutiveFailures = 0,
                disabledReason = null,
                isEnabled = true,
            )
        )
    }

    override suspend fun listKeysForTask(taskRole: TaskRole): List<RoutableProviderKey> {
        val entities = if (taskRole.usesMaintenanceList) {
            providerDao.getEnabledKeysForMaintenance()
        } else {
            providerDao.getEnabledKeysForNarration()
        }
        return entities.mapNotNull { entity ->
            val type = ProviderType.entries.firstOrNull { it.name == entity.providerType } ?: return@mapNotNull null
            val decrypted = try {
                vault.decrypt(EncryptedSecret(entity.encryptedApiKeyB64, entity.ivB64))
            } catch (_: Throwable) {
                return@mapNotNull null
            }
            RoutableProviderKey(
                id = entity.id,
                providerType = type,
                label = entity.label,
                baseUrl = entity.baseUrl,
                allowLocalHttp = entity.allowLocalHttp,
                apiKeyPlaintext = decrypted,
                modelId = entity.defaultModelId,
                narrationPriority = entity.narrationPriority,
                maintenancePriority = entity.maintenancePriority,
                isEnabled = entity.isEnabled,
                cooldownUntilEpochMs = entity.cooldownUntilEpochMs,
                consecutiveFailures = entity.consecutiveFailures,
            )
        }
    }

    override suspend fun markCooldown(keyId: String, cooldownUntilEpochMs: Long, consecutiveFailures: Int) {
        val existing = providerDao.getProviderKey(keyId) ?: return
        providerDao.upsertProviderKey(
            existing.copy(
                cooldownUntilEpochMs = cooldownUntilEpochMs,
                consecutiveFailures = consecutiveFailures,
            )
        )
    }

    override suspend fun disableKey(keyId: String, reasonPtBr: String) {
        val existing = providerDao.getProviderKey(keyId) ?: return
        providerDao.upsertProviderKey(
            existing.copy(
                isEnabled = false,
                disabledReason = reasonPtBr,
            )
        )
    }

    override suspend fun resetHealth(keyId: String) {
        val existing = providerDao.getProviderKey(keyId) ?: return
        if (existing.consecutiveFailures != 0 || existing.cooldownUntilEpochMs != 0L) {
            providerDao.upsertProviderKey(
                existing.copy(
                    consecutiveFailures = 0,
                    cooldownUntilEpochMs = 0L,
                )
            )
        }
    }

    override suspend fun recordCallLog(entry: RouterCallLogEntry) {
        providerDao.insertCallLog(
            LlmCallLogEntity(
                id = entry.id,
                campaignId = entry.campaignId,
                sessionId = entry.sessionId,
                turnId = entry.turnId,
                taskRole = entry.taskRole.name,
                providerId = entry.providerId,
                modelId = entry.modelId,
                keyAlias = entry.keyAlias,
                promptTokensEstimated = entry.promptTokensEstimated,
                promptTokensActual = entry.promptTokensActual,
                completionTokensActual = entry.completionTokensActual,
                cachedTokensActual = entry.cachedTokensActual,
                latencyMs = entry.latencyMs,
                estimatedCostUsd = entry.estimatedCostUsd,
                status = entry.status,
                errorDetail = entry.errorDetail,
                createdAtEpochMs = entry.createdAtEpochMs,
            )
        )
    }
}
