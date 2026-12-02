package com.example.data.backup

import android.content.Context
import androidx.room.withTransaction
import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.ClockEntity
import com.example.data.db.entities.CombatStateEntity
import com.example.data.db.entities.EventEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.PlayerNoteEntity
import com.example.data.db.entities.RandomTableEntity
import com.example.data.db.entities.RelationEntity
import com.example.data.db.entities.RollLogEntity
import com.example.data.db.entities.RulesetPackEntity
import com.example.data.db.entities.SessionEntity
import com.example.data.db.entities.SummaryEntity
import com.example.data.db.entities.TurnEntity
import com.example.domain.facts.FactVisibility
import com.example.domain.rules.CurrencyCodec
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@JsonClass(generateAdapter = true)
data class CampaignBackupBundle(
    val schemaVersion: Int = 2,
    val exportedAtEpochMs: Long,
    val campaign: CampaignEntity,
    val sessions: List<SessionEntity>,
    val turns: List<TurnEntity>,
    val events: List<EventEntity>,
    val summaries: List<SummaryEntity>,
    val characters: List<CharacterEntity>,
    val inventory: List<InventoryItemEntity>,
    val rollLogs: List<RollLogEntity>,
    val combatState: CombatStateEntity?,
    val entities: List<GameEntityRecord>,
    val facts: List<FactEntity>,
    val clocks: List<ClockEntity>,
    val relations: List<RelationEntity>,
    val playerNotes: List<PlayerNoteEntity>,
    val randomTables: List<RandomTableEntity> = emptyList(),
    val rulesetPack: RulesetPackEntity? = null,
)

data class CampaignImportSummary(
    val campaignId: String,
    val title: String,
    val turnsImported: Int,
    val clonedWithNewId: Boolean,
)

data class SessionCloseSummary(
    val closedSessionNumber: Int,
    val nextSessionNumber: Int,
    val totalTurns: Int,
    val backupFileName: String?,
    val recapText: String,
)

class CampaignBackupManager(
    private val context: Context,
    private val db: GrimorioDatabase,
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val bundleAdapter = moshi.adapter(CampaignBackupBundle::class.java).indent("  ")
    private val intListAdapter = moshi.adapter<List<Int>>(
        Types.newParameterizedType(List::class.java, Int::class.javaObjectType)
    )

    suspend fun exportCampaignJson(campaignId: String): Result<String> {
        val campaign = db.campaignDao().getCampaign(campaignId)
            ?: return Result.failure(IllegalStateException("Campanha não encontrada para exportação."))

        val allTables = db.worldDao().getRandomTables(campaignId)
        val exportTables = allTables.filter { it.campaignId == campaignId || (!it.isBuiltIn && it.campaignId == null) }

        val bundle = CampaignBackupBundle(
            schemaVersion = 2,
            exportedAtEpochMs = System.currentTimeMillis(),
            campaign = campaign,
            sessions = db.campaignDao().getSessionsForCampaign(campaignId),
            turns = db.campaignDao().getAllTurnsForCampaign(campaignId),
            events = db.campaignDao().getAllEventsForCampaign(campaignId),
            summaries = db.campaignDao().getAllSummariesForCampaign(campaignId),
            characters = db.characterDao().getCharacters(campaignId),
            inventory = db.characterDao().getAllInventoryForCampaign(campaignId),
            rollLogs = db.characterDao().getAllRollLogsForCampaign(campaignId),
            combatState = db.characterDao().getCombatState(campaignId),
            entities = db.worldDao().getEntities(campaignId),
            facts = db.worldDao().getAllFactsForCampaign(campaignId),
            clocks = db.worldDao().getAllClocksForCampaign(campaignId),
            relations = db.worldDao().getRelations(campaignId),
            playerNotes = db.worldDao().getAllPlayerNotesForCampaign(campaignId),
            randomTables = exportTables,
            rulesetPack = db.characterDao().getRulesetPack(campaign.rulesetPackId),
        )
        return Result.success(bundleAdapter.toJson(bundle))
    }

    suspend fun importCampaignJson(jsonText: String): Result<CampaignImportSummary> {
        if (jsonText.isBlank()) {
            return Result.failure(IllegalArgumentException("O arquivo de backup está vazio."))
        }
        val parsed = try {
            bundleAdapter.fromJson(jsonText)
        } catch (t: Throwable) {
            return Result.failure(IllegalArgumentException("Backup JSON inválido: ${t.message}"))
        } ?: return Result.failure(IllegalArgumentException("Não foi possível ler o backup."))

        if (parsed.schemaVersion !in 1..2 || parsed.campaign.title.isBlank()) {
            return Result.failure(IllegalArgumentException("Formato de backup incompatível (versão ${parsed.schemaVersion})."))
        }

        val existing = db.campaignDao().getCampaign(parsed.campaign.id)
        val shouldClone = existing != null
        val newCampaignId = if (shouldClone) UUID.randomUUID().toString() else parsed.campaign.id

        val sessionIdMap = parsed.sessions.associate {
            it.id to if (shouldClone) UUID.randomUUID().toString() else it.id
        }
        val turnIdMap = parsed.turns.associate {
            it.id to if (shouldClone) UUID.randomUUID().toString() else it.id
        }
        val charIdMap = parsed.characters.associate {
            it.id to if (shouldClone) UUID.randomUUID().toString() else it.id
        }
        val entityIdMap = parsed.entities.associate {
            it.id to if (shouldClone) UUID.randomUUID().toString() else it.id
        }
        val factIdMap = parsed.facts.associate {
            it.id to if (shouldClone) UUID.randomUUID().toString() else it.id
        }

        val targetCampaign = if (shouldClone) {
            parsed.campaign.copy(
                id = newCampaignId,
                title = "${parsed.campaign.title} (Importada)",
                currentLocationId = parsed.campaign.currentLocationId?.let { entityIdMap[it] ?: it },
                updatedAtEpochMs = System.currentTimeMillis(),
            )
        } else {
            parsed.campaign
        }

        db.withTransaction {
            parsed.rulesetPack?.let { pack ->
                if (db.characterDao().getRulesetPack(pack.id) == null) {
                    db.characterDao().upsertRulesetPack(pack)
                }
            }
            db.campaignDao().upsertCampaign(targetCampaign)

            parsed.sessions.forEach { s ->
                db.campaignDao().upsertSession(
                    s.copy(
                        id = sessionIdMap[s.id] ?: s.id,
                        campaignId = newCampaignId,
                    )
                )
            }

            parsed.turns.forEach { t ->
                db.campaignDao().insertTurn(
                    t.copy(
                        id = turnIdMap[t.id] ?: t.id,
                        campaignId = newCampaignId,
                        sessionId = sessionIdMap[t.sessionId] ?: t.sessionId,
                        parentTurnId = t.parentTurnId?.let { turnIdMap[it] ?: it },
                    )
                )
            }

            if (parsed.events.isNotEmpty()) {
                db.campaignDao().insertEvents(
                    parsed.events.map { e ->
                        e.copy(
                            id = if (shouldClone) UUID.randomUUID().toString() else e.id,
                            campaignId = newCampaignId,
                            sessionId = sessionIdMap[e.sessionId] ?: e.sessionId,
                            turnId = turnIdMap[e.turnId] ?: e.turnId,
                        )
                    }
                )
            }

            parsed.summaries.forEach { sum ->
                db.campaignDao().insertSummary(
                    sum.copy(
                        id = if (shouldClone) UUID.randomUUID().toString() else sum.id,
                        campaignId = newCampaignId,
                        sessionId = sum.sessionId?.let { sessionIdMap[it] ?: it },
                    )
                )
            }

            parsed.characters.forEach { ch ->
                val normalizedPurse = CurrencyCodec.fromCharacter(ch.currencyJson, ch.gold)
                db.characterDao().upsertCharacter(
                    ch.copy(
                        id = charIdMap[ch.id] ?: ch.id,
                        campaignId = newCampaignId,
                        gold = normalizedPurse.po,
                        currencyJson = CurrencyCodec.toJson(normalizedPurse),
                    )
                )
            }

            parsed.inventory.forEach { item ->
                db.characterDao().upsertInventoryItem(
                    item.copy(
                        id = if (shouldClone) UUID.randomUUID().toString() else item.id,
                        campaignId = newCampaignId,
                        ownerCharacterId = charIdMap[item.ownerCharacterId] ?: item.ownerCharacterId,
                    )
                )
            }

            if (parsed.rollLogs.isNotEmpty()) {
                db.characterDao().insertRollLogs(
                    parsed.rollLogs.map { log ->
                        log.copy(
                            id = if (shouldClone) UUID.randomUUID().toString() else log.id,
                            campaignId = newCampaignId,
                            turnId = log.turnId?.let { turnIdMap[it] ?: it },
                        )
                    }
                )
            }

            parsed.combatState?.let { combat ->
                db.characterDao().upsertCombatState(
                    combat.copy(
                        id = if (shouldClone) "combat-$newCampaignId" else combat.id,
                        campaignId = newCampaignId,
                    )
                )
            }

            parsed.entities.forEach { ent ->
                db.worldDao().upsertEntity(
                    ent.copy(
                        id = entityIdMap[ent.id] ?: ent.id,
                        campaignId = newCampaignId,
                    )
                )
            }

            if (parsed.facts.isNotEmpty()) {
                db.worldDao().upsertFacts(
                    parsed.facts.map { f ->
                        f.copy(
                            id = factIdMap[f.id] ?: f.id,
                            campaignId = newCampaignId,
                            supersedesFactId = f.supersedesFactId?.let { factIdMap[it] ?: it },
                        )
                    }
                )
            }

            parsed.clocks.forEach { c ->
                db.worldDao().upsertClock(
                    c.copy(
                        id = if (shouldClone) UUID.randomUUID().toString() else c.id,
                        campaignId = newCampaignId,
                    )
                )
            }

            parsed.relations.forEach { r ->
                db.worldDao().upsertRelation(
                    r.copy(
                        id = if (shouldClone) UUID.randomUUID().toString() else r.id,
                        campaignId = newCampaignId,
                        npcEntityId = entityIdMap[r.npcEntityId] ?: r.npcEntityId,
                    )
                )
            }

            parsed.playerNotes.forEach { n ->
                db.worldDao().upsertPlayerNote(
                    n.copy(
                        id = if (shouldClone) UUID.randomUUID().toString() else n.id,
                        campaignId = newCampaignId,
                    )
                )
            }

            parsed.randomTables.forEach { rt ->
                val targetTableCampaignId = if (rt.campaignId == null && !shouldClone) null else newCampaignId
                db.worldDao().upsertRandomTable(
                    rt.copy(
                        id = if (shouldClone || rt.campaignId == null) UUID.randomUUID().toString() else rt.id,
                        campaignId = targetTableCampaignId,
                        isBuiltIn = false,
                    )
                )
            }
        }

        return Result.success(
            CampaignImportSummary(
                campaignId = newCampaignId,
                title = targetCampaign.title,
                turnsImported = parsed.turns.count { !it.isRewound },
                clonedWithNewId = shouldClone,
            )
        )
    }

    suspend fun exportCampaignMarkdown(campaignId: String): Result<String> {
        val campaign = db.campaignDao().getCampaign(campaignId)
            ?: return Result.failure(IllegalStateException("Campanha não encontrada."))
        val turns = db.campaignDao().getAllTurnsForCampaign(campaignId).filter { !it.isRewound }
        val chars = db.characterDao().getCharacters(campaignId)
        val player = chars.firstOrNull { it.isPlayer }
        val inventory = db.characterDao().getAllInventoryForCampaign(campaignId)
        val rollLogs = db.characterDao().getAllRollLogsForCampaign(campaignId)
        val knownFacts = db.worldDao().getAllFactsForCampaign(campaignId)
            .filter { it.status == "ACTIVE" && it.visibility == FactVisibility.PLAYER_KNOWN.name }
        val visibleClocks = db.worldDao().getAllClocksForCampaign(campaignId)
            .filter { !it.visibility.equals(FactVisibility.DM_ONLY.name, ignoreCase = true) }
        val notes = db.worldDao().getAllPlayerNotesForCampaign(campaignId)

        val dateStr = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale("pt", "BR")).format(Date())
        var crit20Count = 0
        var crit1Count = 0
        rollLogs.forEach { log ->
            val faces = try { intListAdapter.fromJson(log.individualRollsJson).orEmpty() } catch (_: Throwable) { emptyList() }
            if (faces.firstOrNull() == 20) crit20Count++
            if (faces.firstOrNull() == 1) crit1Count++
        }

        val md = buildString {
            appendLine("# ${campaign.title}")
            appendLine("*Exportado pelo Grimório IA em $dateStr*")
            appendLine()
            appendLine("- **Gênero / Tom:** ${campaign.genreTone}")
            appendLine("- **Local Atual:** ${campaign.currentLocationName}")
            if (campaign.settingDescription.isNotBlank()) {
                appendLine("- **Premissa:** ${campaign.settingDescription}")
            }
            appendLine()

            if (player != null) {
                val purse = CurrencyCodec.fromCharacter(player.currencyJson, player.gold)
                appendLine("## Ficha — ${player.name} (${player.archetypeOrClass}, Nível ${player.level})")
                appendLine("- **PV:** ${player.hpCurrent}/${player.hpMax} | **CA:** ${player.defenseAc} | **Estresse:** ${player.stressCurrent}/${player.stressMax} | **Moedas:** ${purse.formatPtBr()}")
                if (inventory.isNotEmpty()) {
                    appendLine("- **Inventário:** ${inventory.joinToString(", ") { "${it.name} (x${it.quantity})" }}")
                }
                appendLine()
            }

            if (visibleClocks.isNotEmpty()) {
                appendLine("## Relógios de Progresso")
                visibleClocks.forEach { c ->
                    appendLine("- **${c.title}** (${c.factionOrSource}): ${c.currentSegments}/${c.maxSegments} [${c.status}]")
                }
                appendLine()
            }

            if (knownFacts.isNotEmpty()) {
                appendLine("## Diário — Fatos Conhecidos")
                knownFacts.forEach { f ->
                    appendLine("- **${f.subject}** (${f.predicate}): ${f.objectValue} *(Turno ${f.originTurnIndex})*")
                }
                appendLine()
            }

            if (notes.isNotEmpty()) {
                appendLine("## Anotações do Jogador")
                notes.forEach { n ->
                    appendLine("### ${n.title}")
                    appendLine(n.content)
                    appendLine()
                }
            }

            appendLine("## Crônica da Aventura")
            appendLine()
            turns.forEach { t ->
                appendLine("### Turno ${t.turnIndex}")
                appendLine("> **Você:** ${t.playerAction}")
                appendLine()
                appendLine(t.narration)
                appendLine()
            }

            appendLine("---")
            appendLine("**Estatísticas da Crônica:** ${turns.size} turnos ativos • ${rollLogs.size} rolagens registradas • $crit20Count críticos (20) • $crit1Count falhas críticas (1)")
        }

        return Result.success(md)
    }

    suspend fun saveAutoBackupToAppStorage(campaignId: String): Result<String> {
        val json = exportCampaignJson(campaignId).getOrElse { return Result.failure(it) }
        val backupDir = File(context.filesDir, "backups").apply { mkdirs() }
        val safePrefix = campaignId.take(12)
        val fileName = "auto_backup_${safePrefix}_${System.currentTimeMillis()}.json"
        File(backupDir, fileName).writeText(json, Charsets.UTF_8)

        backupDir.listFiles { f -> f.isFile && f.name.startsWith("auto_backup_${safePrefix}_") }
            ?.sortedByDescending { it.lastModified() }
            ?.drop(5)
            ?.forEach { it.delete() }

        return Result.success(fileName)
    }

    suspend fun closeSessionAndBackup(
        campaignId: String,
        recapText: String,
    ): Result<SessionCloseSummary> {
        val campaign = db.campaignDao().getCampaign(campaignId)
            ?: return Result.failure(IllegalStateException("Campanha não encontrada."))
        val activeSession = db.campaignDao().getActiveSession(campaignId)
        val closedNumber = activeSession?.sessionNumber ?: 1
        val nextNumber = closedNumber + 1
        val now = System.currentTimeMillis()
        val activeTurns = db.campaignDao().getAllTurnsForCampaign(campaignId).count { !it.isRewound }

        db.withTransaction {
            if (activeSession != null) {
                db.campaignDao().upsertSession(
                    activeSession.copy(
                        endedAtEpochMs = now,
                        recapText = recapText,
                    )
                )
            }
            db.campaignDao().upsertSession(
                SessionEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = campaignId,
                    sessionNumber = nextNumber,
                    title = "Sessão $nextNumber",
                    startedAtEpochMs = now + 1L,
                    endedAtEpochMs = null,
                    recapText = null,
                    spendingCapUsd = activeSession?.spendingCapUsd,
                    totalTokens = 0L,
                    estimatedCostUsd = 0.0,
                )
            )
            db.campaignDao().updateCampaign(campaign.copy(updatedAtEpochMs = now))
        }

        val backupFileName = saveAutoBackupToAppStorage(campaignId).getOrNull()
        return Result.success(
            SessionCloseSummary(
                closedSessionNumber = closedNumber,
                nextSessionNumber = nextNumber,
                totalTurns = activeTurns,
                backupFileName = backupFileName,
                recapText = recapText,
            )
        )
    }
}
