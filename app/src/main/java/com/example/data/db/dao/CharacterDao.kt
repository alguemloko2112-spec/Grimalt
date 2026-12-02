package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.CombatStateEntity
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.RollLogEntity
import com.example.data.db.entities.RulesetPackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CharacterDao {
    @Query("SELECT * FROM character WHERE campaign_id = :campaignId ORDER BY is_player DESC, name ASC")
    fun observeCharacters(campaignId: String): Flow<List<CharacterEntity>>

    @Query("SELECT * FROM character WHERE campaign_id = :campaignId AND is_player = 1 LIMIT 1")
    suspend fun getPlayerCharacter(campaignId: String): CharacterEntity?

    @Query("SELECT * FROM character WHERE campaign_id = :campaignId")
    suspend fun getCharacters(campaignId: String): List<CharacterEntity>

    @Upsert
    suspend fun upsertCharacter(character: CharacterEntity)

    @Query("SELECT * FROM inventory_item WHERE campaign_id = :campaignId ORDER BY is_equipped DESC, name ASC")
    fun observeInventory(campaignId: String): Flow<List<InventoryItemEntity>>

    @Query("SELECT * FROM inventory_item WHERE owner_character_id = :characterId")
    suspend fun getInventoryForCharacter(characterId: String): List<InventoryItemEntity>

    @Query("SELECT * FROM inventory_item WHERE id = :itemId LIMIT 1")
    suspend fun getInventoryItem(itemId: String): InventoryItemEntity?

    @Upsert
    suspend fun upsertInventoryItem(item: InventoryItemEntity)

    @Query("DELETE FROM inventory_item WHERE id = :itemId")
    suspend fun deleteInventoryItem(itemId: String)

    @Query("SELECT * FROM roll_log WHERE campaign_id = :campaignId ORDER BY created_at_epoch_ms DESC LIMIT :limit")
    fun observeRecentRolls(campaignId: String, limit: Int = 50): Flow<List<RollLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRollLogs(logs: List<RollLogEntity>)

    @Query("SELECT * FROM combat_state WHERE campaign_id = :campaignId LIMIT 1")
    fun observeCombatState(campaignId: String): Flow<CombatStateEntity?>

    @Query("SELECT * FROM combat_state WHERE campaign_id = :campaignId LIMIT 1")
    suspend fun getCombatState(campaignId: String): CombatStateEntity?

    @Upsert
    suspend fun upsertCombatState(state: CombatStateEntity)

    @Query("SELECT * FROM ruleset_pack ORDER BY is_built_in DESC, name ASC")
    fun observeRulesetPacks(): Flow<List<RulesetPackEntity>>

    @Query("SELECT * FROM ruleset_pack WHERE id = :packId")
    suspend fun getRulesetPack(packId: String): RulesetPackEntity?

    @Upsert
    suspend fun upsertRulesetPack(pack: RulesetPackEntity)

    @Query("SELECT * FROM inventory_item WHERE campaign_id = :campaignId ORDER BY name ASC")
    suspend fun getAllInventoryForCampaign(campaignId: String): List<InventoryItemEntity>

    @Query("SELECT * FROM roll_log WHERE campaign_id = :campaignId ORDER BY turn_index ASC, created_at_epoch_ms ASC")
    suspend fun getAllRollLogsForCampaign(campaignId: String): List<RollLogEntity>
}
