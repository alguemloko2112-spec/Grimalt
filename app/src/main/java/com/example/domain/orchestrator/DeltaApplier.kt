package com.example.domain.orchestrator

import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.ClockEntity
import com.example.data.db.entities.EventEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.RelationEntity
import com.example.data.db.entities.TurnEntity
import com.example.data.repository.CommittedTurnBundle
import com.example.domain.facts.CanonicalFact
import com.example.domain.facts.EntityLifecycleSnapshot
import com.example.domain.facts.FactInvariantChecker
import com.example.domain.facts.FactStatus
import com.example.domain.facts.FactVisibility
import com.example.domain.llm.LlmResponse
import com.example.domain.protocol.ParsedMasterResponse
import com.example.domain.rules.ActiveWound
import com.example.domain.rules.CharacterSheetState
import com.example.domain.rules.CombatTrackerState
import com.example.domain.rules.CombatantEntry
import com.example.domain.rules.EquipSlot
import com.example.domain.rules.ItemCategory
import com.example.domain.rules.ItemContainer
import com.example.domain.rules.RulesEngine
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import java.util.UUID

class DeltaApplier(
    private val factInvariantChecker: FactInvariantChecker,
    private val moshi: Moshi,
) {
    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )
    private val stringIntMapAdapter = moshi.adapter<Map<String, Int>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Integer::class.javaObjectType)
    )
    private val woundListAdapter = moshi.adapter<List<ActiveWound>>(
        Types.newParameterizedType(List::class.java, ActiveWound::class.java)
    )
    private val combatantListAdapter = moshi.adapter<List<CombatantEntry>>(
        Types.newParameterizedType(List::class.java, CombatantEntry::class.java)
    )

    fun buildCommittedBundle(
        campaign: CampaignEntity,
        sessionId: String,
        turnIndex: Int,
        playerAction: String,
        parsed: ParsedMasterResponse,
        llmMeta: LlmResponse,
        playerCharacter: CharacterEntity?,
        currentInventory: List<InventoryItemEntity>,
        activeFacts: List<CanonicalFact>,
        entities: List<GameEntityRecord>,
        clocks: List<ClockEntity>,
        relations: List<RelationEntity>,
        rulesEngine: RulesEngine,
        resolvedRolls: List<ResolvedRollEntry>,
        nowMs: Long,
    ): Pair<CommittedTurnBundle, List<String>> {
        val warnings = mutableListOf<String>()
        val payload = parsed.payload
        val turnId = UUID.randomUUID().toString()
        val events = mutableListOf<EventEntity>()

        val entitySnapshots = entities.map { EntityLifecycleSnapshot(it.id, it.name, it.isAlive) }
        val invariantReport = factInvariantChecker.validatePayloadInvariants(
            payload = payload,
            activeFacts = activeFacts,
            knownEntities = entitySnapshots,
        )
        if (!invariantReport.isValid) {
            invariantReport.violations.forEach { warnings += it.messagePtBr }
        }

        // 1. Character HP / Stress / Wounds / Conditions via RulesEngine
        var updatedChar = playerCharacter
        if (updatedChar != null) {
            var sheet = toSheetState(updatedChar)
            val newConditions = sheet.conditions.toMutableSet()
            payload.state.conditions.forEach { if (it.isNotBlank()) newConditions += it.trim().lowercase() }

            val playerHpDelta = payload.state.hp
                .filter { it.who.equals("player", true) || it.who.equals("jogador", true) || it.who.equals(updatedChar.name, true) }
                .sumOf { it.delta }

            val woundsList = sheet.wounds.toMutableList()
            if (playerHpDelta != 0) {
                val hpOutcome = rulesEngine.applyHpDelta(sheet, playerHpDelta) { UUID.randomUUID().toString() }
                sheet = sheet.copy(hpCurrent = hpOutcome.newHp)
                hpOutcome.newWound?.let { wound ->
                    woundsList += wound
                    events += makeEvent(
                        campaignId = campaign.id,
                        sessionId = sessionId,
                        turnId = turnId,
                        turnIndex = turnIndex,
                        type = "WOUND_CHANGE",
                        payloadJson = """{"label":"${wound.label.escapeJson()}","severity":"${wound.severity.name}"}""",
                        searchableText = "${updatedChar.name} sofreu ${wound.label}",
                        importance = 8,
                        nowMs = nowMs,
                    )
                }
                newConditions += hpOutcome.addedConditions
                events += makeEvent(
                    campaignId = campaign.id,
                    sessionId = sessionId,
                    turnId = turnId,
                    turnIndex = turnIndex,
                    type = "HP_DELTA",
                    payloadJson = """{"delta":$playerHpDelta,"newHp":${hpOutcome.newHp}}""",
                    searchableText = "${updatedChar.name} PV delta $playerHpDelta para ${hpOutcome.newHp}",
                    importance = 6,
                    nowMs = nowMs,
                )
            }

            val playerStressDelta = payload.state.stress
                .filter { it.who.equals("player", true) || it.who.equals("jogador", true) || it.who.equals(updatedChar.name, true) }
                .sumOf { it.delta }
            if (playerStressDelta != 0) {
                val stressOutcome = rulesEngine.applyStressDelta(sheet.copy(wounds = woundsList), playerStressDelta)
                sheet = sheet.copy(stressCurrent = stressOutcome.newStress)
                newConditions += stressOutcome.addedConditions
                events += makeEvent(
                    campaignId = campaign.id,
                    sessionId = sessionId,
                    turnId = turnId,
                    turnIndex = turnIndex,
                    type = "STRESS_DELTA",
                    payloadJson = """{"delta":$playerStressDelta,"newStress":${stressOutcome.newStress}}""",
                    searchableText = "${updatedChar.name} estresse delta $playerStressDelta",
                    importance = 6,
                    nowMs = nowMs,
                )
            }

            updatedChar = updatedChar.copy(
                hpCurrent = sheet.hpCurrent,
                stressCurrent = sheet.stressCurrent,
                woundsJson = woundListAdapter.toJson(woundsList),
                conditionsJson = stringListAdapter.toJson(newConditions.toList()),
                updatedAtEpochMs = nowMs,
            )
        }

        // 2. Inventory Items
        val upsertedItems = mutableListOf<InventoryItemEntity>()
        val deletedItemIds = mutableListOf<String>()
        if (updatedChar != null) {
            val inventoryMap = currentInventory.associateBy { it.name.lowercase() }.toMutableMap()
            for (op in payload.state.items) {
                val key = op.name.trim().lowercase()
                val existing = inventoryMap[key]
                when (op.op.uppercase()) {
                    "ADD" -> {
                        val updated = existing?.copy(
                            quantity = existing.quantity + op.qty,
                            updatedAtEpochMs = nowMs,
                        ) ?: InventoryItemEntity(
                            id = UUID.randomUUID().toString(),
                            campaignId = campaign.id,
                            ownerCharacterId = updatedChar.id,
                            name = op.name.trim(),
                            description = "",
                            quantity = op.qty,
                            unitWeight = op.weight ?: 1.0,
                            isEquipped = false,
                            tagsJson = "[]",
                            updatedAtEpochMs = nowMs,
                            category = inferCategory(op.name).name,
                            containerId = ItemContainer.BACKPACK.name,
                            equipSlot = EquipSlot.NONE.name,
                            slots = if ((op.weight ?: 1.0) <= 0.3) 0.5 else 1.0,
                        )
                        inventoryMap[key] = updated
                        upsertedItems += updated
                    }
                    "REMOVE", "USE" -> if (existing != null) {
                        val remaining = existing.quantity - op.qty
                        if (remaining <= 0) {
                            inventoryMap.remove(key)
                            deletedItemIds += existing.id
                        } else {
                            val updated = existing.copy(quantity = remaining, updatedAtEpochMs = nowMs)
                            inventoryMap[key] = updated
                            upsertedItems += updated
                        }
                    }
                    "EQUIP", "UNEQUIP" -> if (existing != null) {
                        val updated = existing.copy(
                            isEquipped = op.op.equals("EQUIP", ignoreCase = true),
                            updatedAtEpochMs = nowMs,
                        )
                        inventoryMap[key] = updated
                        upsertedItems += updated
                    }
                }
                events += makeEvent(
                    campaignId = campaign.id,
                    sessionId = sessionId,
                    turnId = turnId,
                    turnIndex = turnIndex,
                    type = "ITEM_OP",
                    payloadJson = """{"op":"${op.op}","name":"${op.name.escapeJson()}","qty":${op.qty}}""",
                    searchableText = "${op.op} ${op.name} x${op.qty}",
                    importance = 4,
                    nowMs = nowMs,
                )
            }
        }

        // 3. Facts (only apply valid non-contradicting facts or valid supersedes)
        val blockedFactIndices = mutableSetOf<Int>()
        val activeFactById = activeFacts.filter { it.status == FactStatus.ACTIVE }.associateBy { it.id }
        val addedFacts = mutableListOf<FactEntity>()
        val supersededFacts = mutableMapOf<String, String>()

        payload.facts.forEachIndexed { idx, f ->
            if (!f.supersedes.isNullOrBlank()) {
                if (f.supersedes in activeFactById && !f.supersedeReason.isNullOrBlank()) {
                    supersededFacts[f.supersedes] = f.supersedeReason.trim()
                    events += makeEvent(
                        campaignId = campaign.id,
                        sessionId = sessionId,
                        turnId = turnId,
                        turnIndex = turnIndex,
                        type = "FACT_SUPERSEDED",
                        payloadJson = """{"oldId":"${f.supersedes}","reason":"${f.supersedeReason.escapeJson()}"}""",
                        searchableText = "Fato substituído ${f.subj} ${f.pred}: ${f.supersedeReason}",
                        importance = f.importance,
                        nowMs = nowMs,
                    )
                } else {
                    blockedFactIndices += idx
                }
            }
            if (idx !in blockedFactIndices) {
                val vis = if (f.vis.equals("DM_ONLY", true)) FactVisibility.DM_ONLY else FactVisibility.PLAYER_KNOWN
                val factEntity = FactEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = campaign.id,
                    subject = f.subj.trim(),
                    predicate = f.pred.trim(),
                    objectValue = f.obj.trim(),
                    importance = f.importance.coerceIn(1, 10),
                    visibility = vis.name,
                    knownByJson = stringListAdapter.toJson(f.knownBy.ifEmpty { listOf("PLAYER") }),
                    status = FactStatus.ACTIVE.name,
                    supersedesFactId = f.supersedes,
                    supersedeReason = f.supersedeReason,
                    originTurnIndex = turnIndex,
                    createdAtEpochMs = nowMs,
                )
                addedFacts += factEntity
                events += makeEvent(
                    campaignId = campaign.id,
                    sessionId = sessionId,
                    turnId = turnId,
                    turnIndex = turnIndex,
                    type = "FACT_ADDED",
                    payloadJson = """{"subj":"${f.subj.escapeJson()}","pred":"${f.pred.escapeJson()}","obj":"${f.obj.escapeJson()}"}""",
                    searchableText = "${f.subj} ${f.pred} ${f.obj}",
                    importance = f.importance,
                    nowMs = nowMs,
                )
            }
        }

        // 4. Clocks
        val clockMap = clocks.associateBy { it.id }.toMutableMap()
        val upsertedClocks = mutableListOf<ClockEntity>()
        for (cDelta in payload.clocks) {
            val target = clockMap[cDelta.id] ?: continue
            val nextSeg = (target.currentSegments + cDelta.advance).coerceIn(0, target.maxSegments)
            val nextStatus = if (nextSeg >= target.maxSegments) "TRIGGERED" else target.status
            val updated = target.copy(
                currentSegments = nextSeg,
                status = nextStatus,
                updatedAtEpochMs = nowMs,
            )
            clockMap[cDelta.id] = updated
            upsertedClocks += updated
            events += makeEvent(
                campaignId = campaign.id,
                sessionId = sessionId,
                turnId = turnId,
                turnIndex = turnIndex,
                type = "CLOCK_ADVANCE",
                payloadJson = """{"id":"${target.id}","advance":${cDelta.advance},"current":$nextSeg,"max":${target.maxSegments}}""",
                searchableText = "Relógio ${target.title} avançou para $nextSeg/${target.maxSegments}",
                importance = 7,
                nowMs = nowMs,
            )
        }

        // 5. NPC relations (skip dead NPCs unless resurrected)
        val deadIds = entities.filter { !it.isAlive }.map { it.id.lowercase() }.toSet()
        val relMap = relations.associateBy { it.npcEntityId }.toMutableMap()
        val upsertedRelations = mutableListOf<RelationEntity>()
        for (npcDelta in payload.npcs) {
            if (npcDelta.id.lowercase() in deadIds) continue
            val existing = relMap[npcDelta.id]
            val npcName = entities.firstOrNull { it.id == npcDelta.id }?.name ?: npcDelta.id
            val nextScore = ((existing?.attitudeScore ?: 0) + npcDelta.attitudeDelta).coerceIn(-100, 100)
            val updatedRel = RelationEntity(
                id = existing?.id ?: UUID.randomUUID().toString(),
                campaignId = campaign.id,
                npcEntityId = npcDelta.id,
                npcName = npcName,
                attitudeScore = nextScore,
                trustNotes = npcDelta.note ?: existing?.trustNotes.orEmpty(),
                lastUpdatedTurnIndex = turnIndex,
            )
            relMap[npcDelta.id] = updatedRel
            upsertedRelations += updatedRel
            events += makeEvent(
                campaignId = campaign.id,
                sessionId = sessionId,
                turnId = turnId,
                turnIndex = turnIndex,
                type = "NPC_ATTITUDE",
                payloadJson = """{"npcId":"${npcDelta.id}","delta":${npcDelta.attitudeDelta},"score":$nextScore}""",
                searchableText = "$npcName atitude $nextScore ${npcDelta.note.orEmpty()}",
                importance = 5,
                nowMs = nowMs,
            )
        }

        // 6. Location & World Time
        val nextLocation = payload.state.location?.takeIf { it.isNotBlank() } ?: campaign.currentLocationName
        if (nextLocation != campaign.currentLocationName) {
            events += makeEvent(
                campaignId = campaign.id,
                sessionId = sessionId,
                turnId = turnId,
                turnIndex = turnIndex,
                type = "LOCATION_CHANGE",
                payloadJson = """{"location":"${nextLocation.escapeJson()}"}""",
                searchableText = "Local alterado para $nextLocation",
                importance = 6,
                nowMs = nowMs,
            )
        }
        val nextWorldTime = campaign.worldTimeMinutes + payload.state.timeAdvanceMin.coerceAtLeast(0)
        if (payload.state.timeAdvanceMin > 0) {
            events += makeEvent(
                campaignId = campaign.id,
                sessionId = sessionId,
                turnId = turnId,
                turnIndex = turnIndex,
                type = "TIME_ADVANCE",
                payloadJson = """{"minutes":${payload.state.timeAdvanceMin}}""",
                searchableText = "Tempo avançou ${payload.state.timeAdvanceMin} minutos",
                importance = 2,
                nowMs = nowMs,
            )
        }

        val updatedCampaign = campaign.copy(
            currentLocationName = nextLocation,
            worldTimeMinutes = nextWorldTime,
            lastProviderId = llmMeta.providerId,
            lastModelId = llmMeta.modelId,
            updatedAtEpochMs = nowMs,
        )

        val rollLogs = resolvedRolls.map { it.logEntity.copy(turnId = turnId) }
        rollLogs.forEach { log ->
            events += makeEvent(
                campaignId = campaign.id,
                sessionId = sessionId,
                turnId = turnId,
                turnIndex = turnIndex,
                type = "ROLL",
                payloadJson = """{"expr":"${log.expression}","total":${log.total},"success":${log.success}}""",
                searchableText = "Rolagem ${log.reason} ${log.expression} total ${log.total}",
                importance = 4,
                nowMs = nowMs,
            )
        }

        val turnEntity = TurnEntity(
            id = turnId,
            campaignId = campaign.id,
            sessionId = sessionId,
            turnIndex = turnIndex,
            playerAction = playerAction,
            narration = parsed.narration,
            structuredJson = parsed.rawJson,
            suggestionsJson = stringListAdapter.toJson(payload.suggestions),
            providerId = llmMeta.providerId,
            modelId = llmMeta.modelId,
            inputTokens = llmMeta.promptTokens,
            outputTokens = llmMeta.completionTokens,
            cachedTokens = llmMeta.cachedTokens,
            latencyMs = llmMeta.latencyMs,
            isRewound = false,
            createdAtEpochMs = nowMs,
        )

        return CommittedTurnBundle(
            campaignUpdated = updatedCampaign,
            turn = turnEntity,
            events = events,
            updatedPlayerCharacter = updatedChar,
            upsertedItems = upsertedItems,
            deletedItemIds = deletedItemIds,
            addedFacts = addedFacts,
            supersededFacts = supersededFacts,
            upsertedClocks = upsertedClocks,
            upsertedRelations = upsertedRelations,
            rollLogs = rollLogs,
        ) to warnings
    }

    fun toSheetState(entity: CharacterEntity): CharacterSheetState {
        val attrs = try {
            stringIntMapAdapter.fromJson(entity.attributesJson).orEmpty()
        } catch (_: Throwable) {
            mapOf("FOR" to 10, "DES" to 10, "CON" to 10, "INT" to 10, "SAB" to 10, "CAR" to 10)
        }
        val skills = try {
            stringListAdapter.fromJson(entity.skillsJson).orEmpty().toSet()
        } catch (_: Throwable) {
            emptySet()
        }
        val wounds = try {
            woundListAdapter.fromJson(entity.woundsJson).orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val conditions = try {
            stringListAdapter.fromJson(entity.conditionsJson).orEmpty().toSet()
        } catch (_: Throwable) {
            emptySet()
        }
        return CharacterSheetState(
            id = entity.id,
            name = entity.name,
            level = entity.level,
            hpCurrent = entity.hpCurrent,
            hpMax = entity.hpMax,
            baseDefense = entity.defenseAc,
            stressCurrent = entity.stressCurrent,
            stressMax = entity.stressMax,
            attributes = attrs,
            proficientSkills = skills,
            wounds = wounds,
            conditions = conditions,
            gold = entity.gold,
        )
    }

    fun parseCombatState(
        combatantsJson: String,
        isActive: Boolean,
        roundNumber: Int,
        activeIndex: Int,
    ): CombatTrackerState {
        val combatants = try {
            combatantListAdapter.fromJson(combatantsJson).orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        return CombatTrackerState(
            isActive = isActive,
            roundNumber = roundNumber,
            activeIndex = activeIndex,
            combatants = combatants,
        )
    }

    fun encodeCombatants(combatants: List<CombatantEntry>): String =
        combatantListAdapter.toJson(combatants)

    private fun inferCategory(name: String): ItemCategory {
        val lower = name.lowercase()
        return when {
            lower.contains("espada") || lower.contains("lâmina") || lower.contains("adaga") ||
                lower.contains("arco") || lower.contains("machado") || lower.contains("lança") -> ItemCategory.WEAPON
            lower.contains("escudo") -> ItemCategory.SHIELD
            lower.contains("armadura") || lower.contains("cota") ||
                lower.contains("elmo") || lower.contains("capa") -> ItemCategory.ARMOR
            lower.contains("poção") || lower.contains("ração") || lower.contains("tocha") ||
                lower.contains("óleo") || lower.contains("bandagem") -> ItemCategory.POTION
            lower.contains("gazua") || lower.contains("corda") || lower.contains("lanterna") ||
                lower.contains("pé-de-cabra") -> ItemCategory.TOOL
            lower.contains("chave") || lower.contains("carta") || lower.contains("pergaminho") ||
                lower.contains("diário") || lower.contains("selo") -> ItemCategory.QUEST
            lower.contains("anel") || lower.contains("relíquia") || lower.contains("gema") -> ItemCategory.TREASURE
            else -> ItemCategory.GERAL
        }
    }

    private fun makeEvent(
        campaignId: String,
        sessionId: String,
        turnId: String,
        turnIndex: Int,
        type: String,
        payloadJson: String,
        searchableText: String,
        importance: Int,
        nowMs: Long,
    ) = EventEntity(
        id = UUID.randomUUID().toString(),
        campaignId = campaignId,
        sessionId = sessionId,
        turnId = turnId,
        turnIndex = turnIndex,
        eventType = type,
        payloadJson = payloadJson,
        searchableText = searchableText,
        importance = importance,
        isPinned = false,
        createdAtEpochMs = nowMs,
    )

    private fun String.escapeJson(): String =
        replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", " ")
}
