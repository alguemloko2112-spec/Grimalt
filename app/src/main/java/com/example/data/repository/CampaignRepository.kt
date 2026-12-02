package com.example.data.repository

import androidx.room.withTransaction
import androidx.sqlite.db.SimpleSQLiteQuery
import com.example.data.db.Fts5SchemaInitializer
import com.example.data.db.FtsEngine
import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.ClockEntity
import com.example.data.db.entities.EventEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.RandomTableEntity
import com.example.data.db.entities.RelationEntity
import com.example.data.db.entities.RollLogEntity
import com.example.data.db.entities.RulesetPackEntity
import com.example.data.db.entities.SessionEntity
import com.example.data.db.entities.TurnEntity
import com.example.domain.rules.CurrencyCodec
import com.example.domain.rules.CurrencyPurse
import com.example.domain.rules.DefaultRulesets
import com.example.domain.rules.ItemContainer
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.Flow
import java.util.UUID

data class CommittedTurnBundle(
    val campaignUpdated: CampaignEntity,
    val turn: TurnEntity,
    val events: List<EventEntity>,
    val updatedPlayerCharacter: CharacterEntity?,
    val upsertedItems: List<InventoryItemEntity> = emptyList(),
    val deletedItemIds: List<String> = emptyList(),
    val addedFacts: List<FactEntity> = emptyList(),
    val supersededFacts: Map<String, String> = emptyMap(),
    val upsertedClocks: List<ClockEntity> = emptyList(),
    val upsertedRelations: List<RelationEntity> = emptyList(),
    val rollLogs: List<RollLogEntity> = emptyList(),
)

class CampaignRepository(
    private val db: GrimorioDatabase,
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val campaignDao = db.campaignDao()
    private val worldDao = db.worldDao()
    private val characterDao = db.characterDao()
    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )

    fun observeCampaigns(): Flow<List<CampaignEntity>> = campaignDao.observeCampaigns()

    fun observeCampaign(campaignId: String): Flow<CampaignEntity?> = campaignDao.observeCampaign(campaignId)

    fun observeActiveTurns(campaignId: String): Flow<List<TurnEntity>> = campaignDao.observeActiveTurns(campaignId)

    fun observePlayerKnownFacts(campaignId: String): Flow<List<FactEntity>> = worldDao.observePlayerKnownFacts(campaignId)

    fun observeEntities(campaignId: String): Flow<List<GameEntityRecord>> = worldDao.observeEntities(campaignId)

    fun observeClocks(campaignId: String): Flow<List<ClockEntity>> = worldDao.observeClocks(campaignId)

    fun observeCharacters(campaignId: String): Flow<List<CharacterEntity>> = characterDao.observeCharacters(campaignId)

    fun observeInventory(campaignId: String): Flow<List<InventoryItemEntity>> = characterDao.observeInventory(campaignId)

    fun observeRandomTables(campaignId: String): Flow<List<RandomTableEntity>> = worldDao.observeRandomTables(campaignId)

    fun observeEvents(campaignId: String): Flow<List<EventEntity>> = campaignDao.observeEvents(campaignId)

    suspend fun ensureBuiltInRulesetSeeded() {
        val existing = characterDao.getRulesetPack(DefaultRulesets.HYBRID_D20_ID)
        if (existing == null) {
            characterDao.upsertRulesetPack(
                RulesetPackEntity(
                    id = DefaultRulesets.HYBRID_D20_ID,
                    name = "Híbrido d20 — Clássico & Sombrio",
                    version = "1.0.0",
                    isBuiltIn = true,
                    jsonContent = DefaultRulesets.HYBRID_D20_JSON,
                    createdAtEpochMs = System.currentTimeMillis(),
                    schemaVersion = 1,
                    mechanicType = "D20_MODULAR",
                )
            )
        }
    }

    suspend fun commitTurnAtomically(bundle: CommittedTurnBundle) {
        db.withTransaction {
            campaignDao.updateCampaign(bundle.campaignUpdated)
            campaignDao.insertTurn(bundle.turn)
            if (bundle.events.isNotEmpty()) {
                campaignDao.insertEvents(bundle.events)
            }
            bundle.updatedPlayerCharacter?.let { characterDao.upsertCharacter(it) }
            bundle.upsertedItems.forEach { characterDao.upsertInventoryItem(it) }
            bundle.deletedItemIds.forEach { characterDao.deleteInventoryItem(it) }
            if (bundle.addedFacts.isNotEmpty()) {
                worldDao.upsertFacts(bundle.addedFacts)
            }
            bundle.supersededFacts.forEach { (factId, reason) ->
                worldDao.markFactSuperseded(factId, reason)
            }
            bundle.upsertedClocks.forEach { worldDao.upsertClock(it) }
            bundle.upsertedRelations.forEach { worldDao.upsertRelation(it) }
            if (bundle.rollLogs.isNotEmpty()) {
                characterDao.insertRollLogs(bundle.rollLogs)
            }
        }
    }

    suspend fun rewindToTurn(campaignId: String, targetTurnIndex: Int) {
        db.withTransaction {
            val latest = campaignDao.getLatestActiveTurnIndex(campaignId)
            if (targetTurnIndex >= latest) return@withTransaction
            campaignDao.markTurnsRewoundAfter(campaignId, targetTurnIndex)
            val rewindEvent = EventEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                sessionId = campaignDao.getActiveSession(campaignId)?.id ?: "rewind",
                turnId = "rewind-$targetTurnIndex-${System.currentTimeMillis()}",
                turnIndex = targetTurnIndex,
                eventType = "TURN_REWOUND",
                payloadJson = "{\"rewoundFrom\":$latest,\"rewoundTo\":$targetTurnIndex}",
                searchableText = "Retrocesso de turno de $latest para $targetTurnIndex",
                importance = 3,
                isPinned = false,
                createdAtEpochMs = System.currentTimeMillis(),
            )
            campaignDao.insertEvents(listOf(rewindEvent))
        }
    }

    suspend fun recordRuleDecisionEvent(
        campaignId: String,
        title: String,
        detail: String,
        payloadJson: String = "{}",
    ) {
        val now = System.currentTimeMillis()
        val sessionId = campaignDao.getActiveSession(campaignId)?.id ?: "system"
        val latestTurn = campaignDao.getLatestActiveTurnIndex(campaignId)
        val event = EventEntity(
            id = UUID.randomUUID().toString(),
            campaignId = campaignId,
            sessionId = sessionId,
            turnId = "rule-decision-$now",
            turnIndex = latestTurn,
            eventType = "RULE_DECISION",
            payloadJson = payloadJson,
            searchableText = "$title — $detail",
            importance = 5,
            isPinned = false,
            createdAtEpochMs = now,
        )
        campaignDao.insertEvents(listOf(event))
    }

    suspend fun searchEntityScores(campaignId: String, rawQuery: String): Map<String, Double> {
        val sanitized = sanitizeFtsQuery(rawQuery)
        if (sanitized.isBlank()) return emptyMap()

        val engine = Fts5SchemaInitializer.lastStatus.engine
        if (engine == FtsEngine.NONE) {
            val entities = worldDao.getEntities(campaignId)
            val terms = sanitized.split(" ").filter { it.length >= 2 }
            return entities.mapNotNull { entity ->
                val haystack = "${entity.name} ${entity.aliasesJson} ${entity.tagsJson} ${entity.cardJson}".lowercase()
                val hits = terms.count { haystack.contains(it) }
                if (hits > 0) entity.id to (hits * 2.5) else null
            }.toMap()
        }

        val sql = if (engine == FtsEngine.FTS5) {
            "SELECT record_id AS recordId, (-bm25(entity_fts) + 1.0) AS rankScore FROM entity_fts WHERE campaign_id = ? AND entity_fts MATCH ? LIMIT 25"
        } else {
            "SELECT record_id AS recordId, 3.0 AS rankScore FROM entity_fts WHERE campaign_id = ? AND entity_fts MATCH ? LIMIT 25"
        }

        return try {
            worldDao.queryFtsHits(SimpleSQLiteQuery(sql, arrayOf(campaignId, sanitized)))
                .associate { it.recordId to it.rankScore.coerceAtLeast(0.5) }
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    suspend fun searchInventoryIds(campaignId: String, rawQuery: String, limit: Int = 10): List<String> {
        val sanitized = sanitizeFtsQuery(rawQuery)
        if (sanitized.isBlank()) return emptyList()

        val engine = Fts5SchemaInitializer.lastStatus.engine
        if (engine == FtsEngine.NONE) {
            val items = characterDao.getAllInventoryForCampaign(campaignId)
            val terms = sanitized.split(" ").filter { it.length >= 2 && it != "or" }
            return items.mapNotNull { item ->
                val haystack = "${item.name} ${item.description} ${item.tagsJson} ${item.propertiesJson} ${item.notes}".lowercase()
                val hits = terms.count { haystack.contains(it) }
                if (hits > 0) item.id to hits else null
            }.sortedByDescending { it.second }.take(limit).map { it.first }
        }

        val sql = if (engine == FtsEngine.FTS5) {
            "SELECT record_id AS recordId, (-bm25(inventory_fts) + 1.0) AS rankScore FROM inventory_fts WHERE campaign_id = ? AND inventory_fts MATCH ? LIMIT $limit"
        } else {
            "SELECT record_id AS recordId, 3.0 AS rankScore FROM inventory_fts WHERE campaign_id = ? AND inventory_fts MATCH ? LIMIT $limit"
        }

        return try {
            worldDao.queryFtsHits(SimpleSQLiteQuery(sql, arrayOf(campaignId, sanitized))).map { it.recordId }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    suspend fun updateCurrencyPurse(campaignId: String, purse: CurrencyPurse) {
        val player = characterDao.getPlayerCharacter(campaignId) ?: return
        val normalized = purse.normalized()
        characterDao.upsertCharacter(
            player.copy(
                gold = normalized.po,
                currencyJson = CurrencyCodec.toJson(normalized),
                updatedAtEpochMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun splitInventoryStack(itemId: String, splitAmount: Int): InventoryItemEntity? {
        val item = characterDao.getInventoryItem(itemId) ?: return null
        if (splitAmount <= 0 || splitAmount >= item.quantity) return null
        val now = System.currentTimeMillis()
        val updated = item.copy(
            quantity = item.quantity - splitAmount,
            updatedAtEpochMs = now,
        )
        val splitCopy = item.copy(
            id = UUID.randomUUID().toString(),
            quantity = splitAmount,
            isEquipped = false,
            equipSlot = "",
            updatedAtEpochMs = now,
        )
        db.withTransaction {
            characterDao.upsertInventoryItem(updated)
            characterDao.upsertInventoryItem(splitCopy)
        }
        return splitCopy
    }

    suspend fun moveInventoryItemContainer(itemId: String, targetContainer: ItemContainer) {
        val item = characterDao.getInventoryItem(itemId) ?: return
        val unequipIfStored = targetContainer == ItemContainer.MOUNT || targetContainer == ItemContainer.STASH
        characterDao.upsertInventoryItem(
            item.copy(
                containerId = targetContainer.name,
                isEquipped = if (unequipIfStored) false else item.isEquipped,
                equipSlot = if (unequipIfStored) "" else item.equipSlot,
                updatedAtEpochMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun sellInventoryItem(campaignId: String, itemId: String, sellQuantity: Int, totalSaleCp: Int) {
        val item = characterDao.getInventoryItem(itemId) ?: return
        val player = characterDao.getPlayerCharacter(campaignId) ?: return
        val qtyToSell = sellQuantity.coerceIn(1, item.quantity)
        val now = System.currentTimeMillis()
        val currentPurse = CurrencyCodec.fromCharacter(player.currencyJson, player.gold)
        val nextPurse = currentPurse.addCp(totalSaleCp.coerceAtLeast(0))

        db.withTransaction {
            if (qtyToSell >= item.quantity) {
                characterDao.deleteInventoryItem(item.id)
            } else {
                characterDao.upsertInventoryItem(
                    item.copy(
                        quantity = item.quantity - qtyToSell,
                        updatedAtEpochMs = now,
                    )
                )
            }
            characterDao.upsertCharacter(
                player.copy(
                    gold = nextPurse.po,
                    currencyJson = CurrencyCodec.toJson(nextPurse),
                    updatedAtEpochMs = now,
                )
            )
        }
    }

    suspend fun createInitialSession(campaignId: String, number: Int, title: String): SessionEntity {
        val session = SessionEntity(
            id = UUID.randomUUID().toString(),
            campaignId = campaignId,
            sessionNumber = number,
            title = title,
            startedAtEpochMs = System.currentTimeMillis(),
            endedAtEpochMs = null,
            recapText = null,
            spendingCapUsd = null,
            totalTokens = 0L,
            estimatedCostUsd = 0.0,
        )
        campaignDao.upsertSession(session)
        return session
    }

    fun parseJsonStringList(json: String): List<String> {
        return try {
            stringListAdapter.fromJson(json).orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun sanitizeFtsQuery(input: String): String {
        return input.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.length >= 3 }
            .distinct()
            .take(8)
            .joinToString(" OR ")
    }
}
