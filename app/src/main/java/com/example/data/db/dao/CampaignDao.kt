package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import androidx.room.Upsert
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.EventEntity
import com.example.data.db.entities.SessionEntity
import com.example.data.db.entities.SummaryEntity
import com.example.data.db.entities.TurnEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface CampaignDao {
    @Query("SELECT * FROM campaign ORDER BY updated_at_epoch_ms DESC")
    fun observeCampaigns(): Flow<List<CampaignEntity>>

    @Query("SELECT * FROM campaign WHERE id = :campaignId")
    fun observeCampaign(campaignId: String): Flow<CampaignEntity?>

    @Query("SELECT * FROM campaign WHERE id = :campaignId")
    suspend fun getCampaign(campaignId: String): CampaignEntity?

    @Upsert
    suspend fun upsertCampaign(campaign: CampaignEntity)

    @Update
    suspend fun updateCampaign(campaign: CampaignEntity)

    @Query("SELECT * FROM session WHERE campaign_id = :campaignId ORDER BY session_number DESC")
    fun observeSessions(campaignId: String): Flow<List<SessionEntity>>

    @Query("SELECT * FROM session WHERE campaign_id = :campaignId AND ended_at_epoch_ms IS NULL ORDER BY session_number DESC LIMIT 1")
    suspend fun getActiveSession(campaignId: String): SessionEntity?

    @Upsert
    suspend fun upsertSession(session: SessionEntity)

    @Query("SELECT * FROM turn WHERE campaign_id = :campaignId AND is_rewound = 0 ORDER BY turn_index ASC")
    fun observeActiveTurns(campaignId: String): Flow<List<TurnEntity>>

    @Query("SELECT * FROM turn WHERE campaign_id = :campaignId AND is_rewound = 0 ORDER BY turn_index DESC LIMIT :limit")
    suspend fun getRecentActiveTurns(campaignId: String, limit: Int): List<TurnEntity>

    @Query("SELECT COALESCE(MAX(turn_index), 0) FROM turn WHERE campaign_id = :campaignId AND is_rewound = 0")
    suspend fun getLatestActiveTurnIndex(campaignId: String): Int

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertTurn(turn: TurnEntity)

    @Query("UPDATE turn SET is_rewound = 1 WHERE campaign_id = :campaignId AND turn_index > :targetTurnIndex AND is_rewound = 0")
    suspend fun markTurnsRewoundAfter(campaignId: String, targetTurnIndex: Int)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertEvents(events: List<EventEntity>)

    @Query("SELECT * FROM event WHERE campaign_id = :campaignId AND turn_index <= :maxTurnIndex ORDER BY turn_index ASC, created_at_epoch_ms ASC")
    suspend fun getEventsUpToTurn(campaignId: String, maxTurnIndex: Int): List<EventEntity>

    @Query("SELECT * FROM summary WHERE campaign_id = :campaignId ORDER BY created_at_epoch_ms DESC")
    fun observeSummaries(campaignId: String): Flow<List<SummaryEntity>>

    @Query("SELECT * FROM summary WHERE campaign_id = :campaignId AND tier = :tier ORDER BY to_turn_index DESC LIMIT :limit")
    suspend fun getLatestSummariesByTier(campaignId: String, tier: String, limit: Int): List<SummaryEntity>

    @Upsert
    suspend fun insertSummary(summary: SummaryEntity)

    @Query("SELECT * FROM session WHERE campaign_id = :campaignId ORDER BY session_number ASC")
    suspend fun getSessionsForCampaign(campaignId: String): List<SessionEntity>

    @Query("SELECT * FROM turn WHERE campaign_id = :campaignId ORDER BY turn_index ASC, created_at_epoch_ms ASC")
    suspend fun getAllTurnsForCampaign(campaignId: String): List<TurnEntity>

    @Query("SELECT * FROM event WHERE campaign_id = :campaignId ORDER BY turn_index ASC, created_at_epoch_ms ASC")
    suspend fun getAllEventsForCampaign(campaignId: String): List<EventEntity>

    @Query("SELECT * FROM event WHERE campaign_id = :campaignId ORDER BY turn_index DESC, created_at_epoch_ms DESC")
    fun observeEvents(campaignId: String): Flow<List<EventEntity>>

    @Query("SELECT * FROM event WHERE campaign_id = :campaignId AND event_type = :eventType ORDER BY turn_index DESC, created_at_epoch_ms DESC")
    suspend fun getEventsByType(campaignId: String, eventType: String): List<EventEntity>

    @Query("SELECT * FROM summary WHERE campaign_id = :campaignId ORDER BY from_turn_index ASC, created_at_epoch_ms ASC")
    suspend fun getAllSummariesForCampaign(campaignId: String): List<SummaryEntity>
}
