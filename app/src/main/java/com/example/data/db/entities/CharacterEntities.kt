package com.example.data.db.entities

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "character",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["campaign_id", "is_player"])],
)
data class CharacterEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    val name: String,
    @ColumnInfo(name = "is_player") val isPlayer: Boolean,
    @ColumnInfo(name = "archetype_or_class") val archetypeOrClass: String,
    val level: Int,
    @ColumnInfo(name = "hp_current") val hpCurrent: Int,
    @ColumnInfo(name = "hp_max") val hpMax: Int,
    @ColumnInfo(name = "defense_ac") val defenseAc: Int,
    @ColumnInfo(name = "stress_current") val stressCurrent: Int,
    @ColumnInfo(name = "stress_max") val stressMax: Int,
    @ColumnInfo(name = "wounds_json") val woundsJson: String,
    @ColumnInfo(name = "attributes_json") val attributesJson: String,
    @ColumnInfo(name = "skills_json") val skillsJson: String,
    @ColumnInfo(name = "conditions_json") val conditionsJson: String,
    val gold: Int,
    @ColumnInfo(name = "max_carry_weight") val maxCarryWeight: Double,
    val notes: String,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
    @ColumnInfo(name = "currency_json", defaultValue = "{}") val currencyJson: String = "{}",
    @ColumnInfo(name = "system_extras_json", defaultValue = "{}") val systemExtrasJson: String = "{}",
)

@Entity(
    tableName = "inventory_item",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        ),
        ForeignKey(
            entity = CharacterEntity::class,
            parentColumns = ["id"],
            childColumns = ["owner_character_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["campaign_id"]),
        Index(value = ["owner_character_id"]),
    ],
)
data class InventoryItemEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    @ColumnInfo(name = "owner_character_id") val ownerCharacterId: String,
    val name: String,
    val description: String,
    val quantity: Int,
    @ColumnInfo(name = "unit_weight") val unitWeight: Double,
    @ColumnInfo(name = "is_equipped") val isEquipped: Boolean,
    @ColumnInfo(name = "tags_json") val tagsJson: String,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
    @ColumnInfo(name = "category", defaultValue = "GERAL") val category: String = "GERAL",
    @ColumnInfo(name = "container_id", defaultValue = "BACKPACK") val containerId: String = "BACKPACK",
    @ColumnInfo(name = "equip_slot", defaultValue = "") val equipSlot: String = "",
    @ColumnInfo(name = "slots", defaultValue = "1.0") val slots: Double = 1.0,
    @ColumnInfo(name = "value_cp", defaultValue = "0") val valueCp: Int = 0,
    @ColumnInfo(name = "properties_json", defaultValue = "[]") val propertiesJson: String = "[]",
    @ColumnInfo(name = "notes", defaultValue = "") val notes: String = "",
    @ColumnInfo(name = "origin", defaultValue = "") val origin: String = "",
    @ColumnInfo(name = "is_quest_item", defaultValue = "0") val isQuestItem: Boolean = false,
)

@Entity(
    tableName = "roll_log",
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
data class RollLogEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    @ColumnInfo(name = "turn_id") val turnId: String?,
    @ColumnInfo(name = "turn_index") val turnIndex: Int,
    @ColumnInfo(name = "request_id") val requestId: String,
    val kind: String,
    val expression: String,
    @ColumnInfo(name = "individual_rolls_json") val individualRollsJson: String,
    val modifier: Int,
    val total: Int,
    val dc: Int?,
    val success: Boolean?,
    @ColumnInfo(name = "advantage_mode") val advantageMode: String,
    val reason: String,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
)

@Entity(
    tableName = "combat_state",
    foreignKeys = [
        ForeignKey(
            entity = CampaignEntity::class,
            parentColumns = ["id"],
            childColumns = ["campaign_id"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index(value = ["campaign_id"], unique = true)],
)
data class CombatStateEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "campaign_id") val campaignId: String,
    @ColumnInfo(name = "is_active") val isActive: Boolean,
    @ColumnInfo(name = "round_number") val roundNumber: Int,
    @ColumnInfo(name = "active_combatant_index") val activeCombatantIndex: Int,
    @ColumnInfo(name = "combatants_json") val combatantsJson: String,
    @ColumnInfo(name = "updated_at_epoch_ms") val updatedAtEpochMs: Long,
)

@Entity(tableName = "ruleset_pack")
data class RulesetPackEntity(
    @PrimaryKey val id: String,
    val name: String,
    val version: String,
    @ColumnInfo(name = "is_built_in") val isBuiltIn: Boolean,
    @ColumnInfo(name = "json_content") val jsonContent: String,
    @ColumnInfo(name = "created_at_epoch_ms") val createdAtEpochMs: Long,
    @ColumnInfo(name = "schema_version", defaultValue = "1") val schemaVersion: Int = 1,
    @ColumnInfo(name = "mechanic_type", defaultValue = "D20_MODULAR") val mechanicType: String = "D20_MODULAR",
)
