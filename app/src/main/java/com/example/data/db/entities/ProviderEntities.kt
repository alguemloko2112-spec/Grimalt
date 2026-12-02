package com.example.data.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "provider_key",
    indices = [
        Index(value = ["provider_type"]),
        Index(value = ["narration_priority"]),
        Index(value = ["maintenance_priority"]),
    ],
)
data class ProviderKeyEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "provider_type") val providerType: String,
    val label: String,
    @ColumnInfo(name = "base_url") val baseUrl: String,
    @ColumnInfo(name = "allow_local_http") val allowLocalHttp: Boolean = false,
    @ColumnInfo(name = "encrypted_api_key_b64") val encryptedApiKeyB64: String,
    @ColumnInfo(name = "iv_b64") val ivB64: String,
    @ColumnInfo(name = "default_model_id") val defaultModelId: String,
    @ColumnInfo(name = "narration_priority") val narrationPriority: Int,
    @ColumnInfo(name = "maintenance_priority") val maintenancePriority: Int,
    @ColumnInfo(name = "is_enabled") val isEnabled: Boolean = true,
    @ColumnInfo(name = "disabled_reason") val disabledReason: String? = null,
    @ColumnInfo(name = "cooldown_until_epoch_ms") val cooldownUntilEpochMs: Long = 0L,
    @ColumnInfo(name = "consecutive_failures") val consecutiveFailures: Int = 0,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)

@Entity(
    tableName = "llm_call_log",
    indices = [
        Index(value = ["campaign_id", "created_at_epoch_ms"]),
        Index(value = ["session_id"]),
    ],
)
data class LlmCallLogEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String?,
    @ColumnInfo(name = "session_id") val sessionId: String?,
    @ColumnInfo(name = "turn_id") val turnId: String?,
    @ColumnInfo(name = "task_role") val taskRole: String,
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "model_id") val modelId: String,
    @ColumnInfo(name = "key_alias") val keyAlias: String,
    @ColumnInfo(name = "prompt_tokens_estimated") val promptTokensEstimated: Int,
    @ColumnInfo(name = "prompt_tokens_actual") val promptTokensActual: Int,
    @ColumnInfo(name = "completion_tokens_actual") val completionTokensActual: Int,
    @ColumnInfo(name = "cached_tokens_actual") val cachedTokensActual: Int,
    @ColumnInfo(name = "latency_ms") val latencyMs: Long,
    @ColumnInfo(name = "estimated_cost_usd") val estimatedCostUsd: Double,
    val status: String,
    @ColumnInfo(name = "error_detail") val errorDetail: String?,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)
