package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Query
import androidx.room.RawQuery
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteQuery
import com.example.data.db.entities.ClockEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.PlayerNoteEntity
import com.example.data.db.entities.RandomTableEntity
import com.example.data.db.entities.RelationEntity
import kotlinx.coroutines.flow.Flow

data class FtsHitRow(
    val recordId: String,
    val rankScore: Double,
)

@Dao
interface WorldDao {
    @Query("SELECT * FROM entity WHERE campaign_id = :campaignId ORDER BY is_pinned DESC, importance DESC, name ASC")
    fun observeEntities(campaignId: String): Flow<List<GameEntityRecord>>

    @Query("SELECT * FROM entity WHERE campaign_id = :campaignId")
    suspend fun getEntities(campaignId: String): List<GameEntityRecord>

    @Query("SELECT * FROM entity WHERE id = :entityId")
    suspend fun getEntity(entityId: String): GameEntityRecord?

    @Upsert
    suspend fun upsertEntity(entity: GameEntityRecord)

    @Query("SELECT * FROM fact WHERE campaign_id = :campaignId AND status = 'ACTIVE' ORDER BY importance DESC, origin_turn_index DESC")
    fun observeActiveFacts(campaignId: String): Flow<List<FactEntity>>

    @Query("SELECT * FROM fact WHERE campaign_id = :campaignId AND status = 'ACTIVE' AND visibility = 'PLAYER_KNOWN' ORDER BY origin_turn_index DESC")
    fun observePlayerKnownFacts(campaignId: String): Flow<List<FactEntity>>

    @Query("SELECT * FROM fact WHERE campaign_id = :campaignId AND status = 'ACTIVE' ORDER BY importance DESC, origin_turn_index DESC")
    suspend fun getActiveFacts(campaignId: String): List<FactEntity>

    @Upsert
    suspend fun upsertFacts(facts: List<FactEntity>)

    @Query("UPDATE fact SET status = 'SUPERSEDED', supersede_reason = :reason WHERE id = :factId")
    suspend fun markFactSuperseded(factId: String, reason: String)

    @Query("SELECT * FROM clock WHERE campaign_id = :campaignId ORDER BY status ASC, updated_at_epoch_ms DESC")
    fun observeClocks(campaignId: String): Flow<List<ClockEntity>>

    @Query("SELECT * FROM clock WHERE campaign_id = :campaignId AND status = 'ACTIVE'")
    suspend fun getActiveClocks(campaignId: String): List<ClockEntity>

    @Upsert
    suspend fun upsertClock(clock: ClockEntity)

    @Query("SELECT * FROM relation WHERE campaign_id = :campaignId ORDER BY attitude_score DESC")
    fun observeRelations(campaignId: String): Flow<List<RelationEntity>>

    @Query("SELECT * FROM relation WHERE campaign_id = :campaignId")
    suspend fun getRelations(campaignId: String): List<RelationEntity>

    @Upsert
    suspend fun upsertRelation(relation: RelationEntity)

    @Query("SELECT * FROM random_table WHERE campaign_id IS NULL OR campaign_id = :campaignId ORDER BY is_built_in DESC, category ASC, culture_or_biome ASC, title ASC")
    fun observeRandomTables(campaignId: String): Flow<List<RandomTableEntity>>

    @Query("SELECT * FROM random_table WHERE campaign_id IS NULL ORDER BY is_built_in DESC, category ASC, culture_or_biome ASC, title ASC")
    fun observeGlobalRandomTables(): Flow<List<RandomTableEntity>>

    @Query("SELECT * FROM random_table WHERE campaign_id IS NULL OR campaign_id = :campaignId ORDER BY is_built_in DESC, category ASC, culture_or_biome ASC, title ASC")
    suspend fun getRandomTables(campaignId: String): List<RandomTableEntity>

    @Query("SELECT * FROM random_table WHERE campaign_id IS NULL")
    suspend fun getGlobalRandomTables(): List<RandomTableEntity>

    @Query("SELECT * FROM random_table WHERE id = :tableId LIMIT 1")
    suspend fun getRandomTable(tableId: String): RandomTableEntity?

    @Upsert
    suspend fun upsertRandomTable(table: RandomTableEntity)

    @Upsert
    suspend fun upsertRandomTables(tables: List<RandomTableEntity>)

    @Query("DELETE FROM random_table WHERE id = :tableId")
    suspend fun deleteRandomTable(tableId: String)

    @Query("SELECT * FROM player_note WHERE campaign_id = :campaignId ORDER BY is_pinned DESC, updated_at_epoch_ms DESC")
    fun observePlayerNotes(campaignId: String): Flow<List<PlayerNoteEntity>>

    @Upsert
    suspend fun upsertPlayerNote(note: PlayerNoteEntity)

    @Query("DELETE FROM player_note WHERE id = :noteId")
    suspend fun deletePlayerNote(noteId: String)

    @RawQuery
    suspend fun queryFtsHits(query: SupportSQLiteQuery): List<FtsHitRow>

    @Query("SELECT * FROM fact WHERE campaign_id = :campaignId ORDER BY origin_turn_index ASC, created_at_epoch_ms ASC")
    suspend fun getAllFactsForCampaign(campaignId: String): List<FactEntity>

    @Query("SELECT * FROM clock WHERE campaign_id = :campaignId ORDER BY updated_at_epoch_ms ASC")
    suspend fun getAllClocksForCampaign(campaignId: String): List<ClockEntity>

    @Query("SELECT * FROM player_note WHERE campaign_id = :campaignId ORDER BY updated_at_epoch_ms ASC")
    suspend fun getAllPlayerNotesForCampaign(campaignId: String): List<PlayerNoteEntity>
}
