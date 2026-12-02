package com.example.data.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "campaign")
data class CampaignEntity(
    @PrimaryKey val id: String,
    val title: String,
    @ColumnInfo(name = "genre_tone") val genreTone: String,
    @ColumnInfo(name = "setting_description") val settingDescription: String,
    @ColumnInfo(name = "campaign_bible") val campaignBible: String,
    @ColumnInfo(name = "style_guide") val styleGuide: String,
    @ColumnInfo(name = "lethality_level") val lethalityLevel: String,
    @ColumnInfo(name = "play_style") val playStyle: String,
    @ColumnInfo(name = "lines_and_veils_json") val linesAndVeilsJson: String,
    @ColumnInfo(name = "ai_companions_enabled") val aiCompanionsEnabled: Boolean,
    @ColumnInfo(name = "ruleset_pack_id") val rulesetPackId: String,
    @ColumnInfo(name = "enabled_rule_modules_json") val enabledRuleModulesJson: String,
    @ColumnInfo(name = "current_location_id") val currentLocationId: String?,
    @ColumnInfo(name = "current_location_name") val currentLocationName: String,
    @ColumnInfo(name = "world_time_minutes") val worldTimeMinutes: Long,
    @ColumnInfo(name = "last_provider_id") val lastProviderId: String?,
    @ColumnInfo(name = "last_model_id") val lastModelId: String?,
    @ColumnInfo(name = "session_zero_completed") val sessionZeroCompleted: Boolean,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
    @ColumnInfo(name = "tone_profile_json", defaultValue = "{}") val toneProfileJson: String = "{}",
    @ColumnInfo(name = "play_style_profile_json", defaultValue = "{}") val playStyleProfileJson: String = "{}",
    @ColumnInfo(name = "pillars_json", defaultValue = "{}") val pillarsJson: String = "{}",
    @ColumnInfo(name = "safety_config_json", defaultValue = "{}") val safetyConfigJson: String = "{}",
    @ColumnInfo(name = "ask_level", defaultValue = "MODERADO") val askLevel: String = "MODERADO",
    @ColumnInfo(name = "house_rules", defaultValue = "") val houseRules: String = "",
    @ColumnInfo(name = "environment_state_json", defaultValue = "{}") val environmentStateJson: String = "{}",
)

@Entity(
    tableName = "session",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["campaign_id"])],
)
data class SessionEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    @ColumnInfo(name = "session_number") val sessionNumber: Int,
    val title: String,
    @ColumnInfo(name = "started_at_epoch_ms") val startedAtEpochMs: Long,
    @ColumnInfo(name = "ended_at_epoch_ms") val endedAtEpochMs: Long?,
    @ColumnInfo(name = "recap_text") val recapText: String?,
    @ColumnInfo(name = "spending_cap_usd") val spendingCapUsd: Double?,
    @ColumnInfo(name = "total_tokens") val totalTokens: Long,
    @ColumnInfo(name = "estimated_cost_usd") val estimatedCostUsd: Double,
)

@Entity(
    tableName = "turn",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["session_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["campaign_id", "turn_index"]),
        Index(value = ["session_id"]),
    ],
)
data class TurnEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "turn_index") val turnIndex: Int,
    @ColumnInfo(name = "player_action") val playerAction: String,
    val narration: String,
    @ColumnInfo(name = "structured_json") val structuredJson: String,
    @ColumnInfo(name = "suggestions_json") val suggestionsJson: String,
    @ColumnInfo(name = "provider_id") val providerId: String,
    @ColumnInfo(name = "model_id") val modelId: String,
    @ColumnInfo(name = "input_tokens") val inputTokens: Int,
    @ColumnInfo(name = "output_tokens") val outputTokens: Int,
    @ColumnInfo(name = "cached_tokens") val cachedTokens: Int,
    @ColumnInfo(name = "latency_ms") val latencyMs: Long,
    @ColumnInfo(name = "is_rewound") val isRewound: Boolean = false,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
    @ColumnInfo(name = "pending_ask_json", defaultValue = "") val pendingAskJson: String = "",
    @ColumnInfo(name = "branch_id", defaultValue = "main") val branchId: String = "main",
    @ColumnInfo(name = "parent_turn_id") val parentTurnId: String? = null,
    @ColumnInfo(name = "rules_snapshot_json", defaultValue = "") val rulesSnapshotJson: String = "",
)

@Entity(
    tableName = "event",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["campaign_id", "turn_index"]),
        Index(value = ["turn_id"]),
    ],
)
data class EventEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    @ColumnInfo(name = "session_id") val sessionId: String,
    @ColumnInfo(name = "turn_id") val turnId: String,
    @ColumnInfo(name = "turn_index") val turnIndex: Int,
    @ColumnInfo(name = "event_type") val eventType: String,
    @ColumnInfo(name = "payload_json") val payloadJson: String,
    @ColumnInfo(name = "searchable_text") val searchableText: String,
    val importance: Int,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean = false,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)

@Entity(
    tableName = "summary",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["campaign_id", "tier"]),
        Index(value = ["session_id"]),
    ],
)
data class SummaryEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    @ColumnInfo(name = "session_id") val sessionId: String?,
    val tier: String,
    @ColumnInfo(name = "from_turn_index") val fromTurnIndex: Int,
    @ColumnInfo(name = "to_turn_index") val toTurnIndex: Int,
    val content: String,
    @ColumnInfo(name = "open_hooks_json") val openHooksJson: String,
    @ColumnInfo(name = "token_estimate") val tokenEstimate: Int,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)
