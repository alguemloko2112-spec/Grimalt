package com.example.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.example.data.db.entities.LlmCallLogEntity
import com.example.data.db.entities.ProviderKeyEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ProviderDao {
    @Query("SELECT * FROM provider_key ORDER BY narration_priority ASC, created_at_epoch_ms ASC")
    fun observeProviderKeys(): Flow<List<ProviderKeyEntity>>

    @Query("SELECT * FROM provider_key WHERE is_enabled = 1 ORDER BY narration_priority ASC")
    suspend fun getEnabledKeysForNarration(): List<ProviderKeyEntity>

    @Query("SELECT * FROM provider_key WHERE is_enabled = 1 ORDER BY maintenance_priority ASC")
    suspend fun getEnabledKeysForMaintenance(): List<ProviderKeyEntity>

    @Query("SELECT * FROM provider_key WHERE id = :id")
    suspend fun getProviderKey(id: String): ProviderKeyEntity?

    @Upsert
    suspend fun upsertProviderKey(key: ProviderKeyEntity)

    @Query("DELETE FROM provider_key WHERE id = :id")
    suspend fun deleteProviderKey(id: String)

    @Query("SELECT * FROM llm_call_log ORDER BY created_at_epoch_ms DESC LIMIT :limit")
    fun observeCallLogs(limit: Int = 100): Flow<List<LlmCallLogEntity>>

    @Query("SELECT * FROM llm_call_log WHERE session_id = :sessionId ORDER BY created_at_epoch_ms DESC")
    fun observeSessionCallLogs(sessionId: String): Flow<List<LlmCallLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertCallLog(log: LlmCallLogEntity)
}
