package com.example.data.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "entity",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["campaign_id", "kind"]),
        Index(value = ["campaign_id", "name"]),
    ],
)
data class GameEntityRecord(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    val kind: String,
    val name: String,
    @ColumnInfo(name = "aliases_json") val aliasesJson: String,
    @ColumnInfo(name = "tags_json") val tagsJson: String,
    @ColumnInfo(name = "card_json") val cardJson: String,
    @ColumnInfo(name = "is_alive") val isAlive: Boolean = true,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean = false,
    val importance: Int = 5,
    @ColumnInfo(name = "last_seen_turn_index") val lastSeenTurnIndex: Int = 0,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "fact",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["campaign_id", "status"]),
        Index(value = ["campaign_id", "visibility"]),
    ],
)
data class FactEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    val subject: String,
    val predicate: String,
    @ColumnInfo(name = "object_value") val objectValue: String,
    val importance: Int,
    val visibility: String,
    @ColumnInfo(name = "known_by_json") val knownByJson: String,
    val status: String = "ACTIVE",
    @ColumnInfo(name = "supersedes_fact_id") val supersedesFactId: String? = null,
    @ColumnInfo(name = "supersede_reason") val supersedeReason: String? = null,
    @ColumnInfo(name = "origin_turn_index") val originTurnIndex: Int,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)

@Entity(
    tableName = "clock",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["campaign_id", "status"])],
)
data class ClockEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    val title: String,
    val description: String,
    @ColumnInfo(name = "faction_or_source") val factionOrSource: String,
    @ColumnInfo(name = "current_segments") val currentSegments: Int,
    @ColumnInfo(name = "max_segments") val maxSegments: Int,
    val visibility: String,
    val status: String,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
)

@Entity(
    tableName = "relation",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [
        Index(value = ["campaign_id", "npc_entity_id"], unique = true),
    ],
)
data class RelationEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    @ColumnInfo(name = "npc_entity_id") val npcEntityId: String,
    @ColumnInfo(name = "npc_name") val npcName: String,
    @ColumnInfo(name = "attitude_score") val attitudeScore: Int,
    @ColumnInfo(name = "trust_notes") val trustNotes: String,
    @ColumnInfo(name = "last_updated_turn_index") val lastUpdatedTurnIndex: Int,
)

@Entity(
    tableName = "random_table",
    indices = [Index(value = ["campaign_id", "category"])],
)
data class RandomTableEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String?,
    val category: String,
    @ColumnInfo(name = "culture_or_biome") val cultureOrBiome: String,
    @ColumnInfo(name = "entries_json") val entriesJson: String,
    @ColumnInfo(name = "recently_used_json") val recentlyUsedJson: String,
    @ColumnInfo(name = "title", defaultValue = "") val title: String = "",
    @ColumnInfo(name = "is_built_in", defaultValue = "0") val isBuiltIn: Boolean = false,
    @ColumnInfo(name = "die_type", defaultValue = "d20") val dieType: String = "d20",
    @ColumnInfo(name = "anti_repeat_mode", defaultValue = "LAST_N") val antiRepeatMode: String = "LAST_N",
    @ColumnInfo(name = "anti_repeat_window", defaultValue = "5") val antiRepeatWindow: Int = 5,
    @ColumnInfo(name = "source_template_id") val sourceTemplateId: String? = null,
    @ColumnInfo(name = "updated_at_epoch_ms", defaultValue = "0") val updatedAtEpochMs: Long = 0L,
)

@Entity(
    tableName = "player_note",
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
data class PlayerNoteEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    val title: String,
    val content: String,
    @ColumnInfo(name = "is_pinned") val isPinned: Boolean = false,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
)
