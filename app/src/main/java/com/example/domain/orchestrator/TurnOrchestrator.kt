package com.example.domain.orchestrator

import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.RollLogEntity
import com.example.data.prefs.AppPreferencesDataStore
import com.example.data.prefs.CostTier
import com.example.data.repository.CampaignRepository
import com.example.domain.context.ContextBuilder
import com.example.domain.context.ContextClockEntry
import com.example.domain.context.ContextInput
import com.example.domain.context.ContextRelationEntry
import com.example.domain.context.ContextSummaryEntry
import com.example.domain.context.ContextTurnEntry
import com.example.domain.context.LorebookCandidate
import com.example.domain.context.ProviderCapabilityProfile
import com.example.domain.context.TokenBudgetConfig
import com.example.domain.dice.AdvantageMode
import com.example.domain.dice.DiceEngine
import com.example.domain.facts.CanonicalFact
import com.example.domain.facts.FactInvariantChecker
import com.example.domain.facts.FactStatus
import com.example.domain.facts.FactVisibility
import com.example.domain.llm.LlmRequestPayload
import com.example.domain.llm.LlmResponse
import com.example.domain.llm.ModelCapabilities
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.RouterOutcome
import com.example.domain.llm.TaskRole
import com.example.domain.prompts.AskLevel
import com.example.domain.prompts.CampaignProfileCodecs
import com.example.domain.protocol.PROTOCOL_DELIMITER
import com.example.domain.protocol.ParsedMasterResponse
import com.example.domain.protocol.ProtocolValidationResult
import com.example.domain.protocol.ProtocolValidator
import com.example.domain.protocol.ReasoningStripper
import com.example.domain.protocol.RollRequestDto
import com.example.domain.rules.CombatantEntry
import com.example.domain.rules.CombatTrackerState
import com.example.domain.rules.EquipSlot
import com.example.domain.rules.InventoryEntry
import com.example.domain.rules.ItemCategory
import com.example.domain.rules.ItemContainer
import com.example.domain.rules.RuleModuleFlag
import com.example.domain.rules.RulesEngine
import com.example.domain.rules.RulesetLoader
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.flow.first
import java.util.UUID

class TurnOrchestrator(
    private val db: GrimorioDatabase,
    private val campaignRepository: CampaignRepository,
    private val preferencesDataStore: AppPreferencesDataStore,
    private val providerRouter: ProviderRouter,
    private val contextBuilder: ContextBuilder,
    private val protocolValidator: ProtocolValidator,
    private val factInvariantChecker: FactInvariantChecker,
    private val rulesetLoader: RulesetLoader,
    private val diceEngine: DiceEngine,
    private val moshi: Moshi,
    private val maintenanceCoordinator: MaintenanceCoordinator? = null,
) {
    private val deltaApplier = DeltaApplier(factInvariantChecker, moshi)
    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )
    private val intListAdapter = moshi.adapter<List<Int>>(
        Types.newParameterizedType(List::class.java, Integer::class.javaObjectType)
    )
    private val combatantListAdapter = moshi.adapter<List<CombatantEntry>>(
        Types.newParameterizedType(List::class.java, CombatantEntry::class.java)
    )

    suspend fun submitPlayerAction(
        campaignId: String,
        playerAction: String,
        injectedOracleNote: String? = null,
        onNarrationStream: ((String) -> Unit)? = null,
    ): TurnStepResult {
        val trimmedAction = playerAction.trim()
        if (trimmedAction.isEmpty()) {
            return TurnStepResult.DeferredFailure("Escreva uma ação antes de enviar.", emptyList())
        }

        // Persist pending action immediately so app kill/network loss never loses player input
        preferencesDataStore.savePendingAction(campaignId, trimmedAction)

        val prefs = preferencesDataStore.preferences.first()
        val campaign = db.campaignDao().getCampaign(campaignId)
            ?: return TurnStepResult.DeferredFailure("Campanha não encontrada.", emptyList())

        val activeSession = db.campaignDao().getActiveSession(campaignId)
            ?: campaignRepository.createInitialSession(campaignId, 1, "Sessão 1")

        if (activeSession.estimatedCostUsd >= prefs.sessionSpendingCapUsd) {
            return TurnStepResult.DeferredFailure(
                errorPtBr = "Limite de gasto da sessão atingido (US$ ${"%.2f".format(prefs.sessionSpendingCapUsd)}).",
                warnings = emptyList(),
                spendingCapReached = true,
            )
        }

        val nextTurnIndex = db.campaignDao().getLatestActiveTurnIndex(campaignId) + 1
        val snapshot = loadContextSnapshot(
            campaign = campaign,
            nextTurnIndex = nextTurnIndex,
            playerAction = trimmedAction,
            narrationWordLimit = prefs.narrationWordLimit,
            injectedOracleNote = injectedOracleNote,
        )

        val streamAccumulator = StringBuilder()
        val firstOutcome = providerRouter.execute(
            campaignId = campaignId,
            sessionId = activeSession.id,
            turnId = null,
            taskRole = TaskRole.NARRATION,
            onStreamDelta = onNarrationStream?.let { emit ->
                { delta: String ->
                    streamAccumulator.append(delta)
                    val clean = extractStreamableProse(streamAccumulator.toString())
                    if (clean.isNotEmpty()) emit(clean)
                }
            },
        ) { caps, shrinkFactor ->
            buildLlmPayload(
                snapshot = snapshot,
                taskRole = TaskRole.NARRATION,
                tier = prefs.costTier,
                caps = caps,
                shrinkFactor = shrinkFactor,
                extraUserAppendix = null,
            )
        }

        val llmResponse = when (firstOutcome) {
            is RouterOutcome.AllFailed -> {
                return TurnStepResult.DeferredFailure(
                    errorPtBr = firstOutcome.lastErrorPtBr,
                    warnings = firstOutcome.warnings,
                )
            }
            is RouterOutcome.Success -> firstOutcome.response
        }

        val validated = validateWithRepairAndScribe(
            campaignId = campaignId,
            sessionId = activeSession.id,
            rawText = llmResponse.text,
        ) ?: return TurnStepResult.DeferredFailure(
            errorPtBr = "Não foi possível validar o retorno estruturado do mestre.",
            warnings = emptyList(),
        )

        val providerSwitched = campaign.lastProviderId != null && campaign.lastProviderId != llmResponse.providerId

        // If AI requested rolls, either auto-roll or pause for player tap
        if (validated.payload.rolls.isNotEmpty()) {
            val rulesEngine = buildRulesEngine(campaign)
            val sheet = deltaApplier.toSheetState(
                db.characterDao().getPlayerCharacter(campaignId)
                    ?: return TurnStepResult.DeferredFailure("Ficha do personagem não encontrada.", emptyList())
            )
            val pendingRequests = validated.payload.rolls.map { req ->
                val (mod, forcedDisadv) = rulesEngine.computeCheckModifier(sheet, req.stat, req.skill)
                val reqAdv = parseAdvantage(req.adv)
                val finalAdv = when {
                    reqAdv == AdvantageMode.ADVANTAGE && forcedDisadv -> AdvantageMode.NORMAL
                    forcedDisadv -> AdvantageMode.DISADVANTAGE
                    else -> reqAdv
                }
                val expr = if (mod >= 0) "1d20+$mod" else "1d20$mod"
                PendingRollRequest(req, expr, finalAdv)
            }

            val pendingSession = PendingRollSession(
                campaignId = campaignId,
                sessionId = activeSession.id,
                turnIndex = nextTurnIndex,
                playerAction = trimmedAction,
                initialNarration = validated.narration,
                providerSwitched = providerSwitched,
                pendingRolls = pendingRequests,
            )

            return if (prefs.autoRollDice) {
                resolveRollsAndCommit(pendingSession)
            } else {
                TurnStepResult.AwaitingPlayerRolls(
                    pending = pendingSession,
                    providerLabel = "${llmResponse.providerType.displayName} (${llmResponse.modelId})",
                )
            }
        }

        // Single-call path (no rolls needed)
        return commitValidatedTurn(
            campaign = campaign,
            sessionId = activeSession.id,
            turnIndex = nextTurnIndex,
            playerAction = trimmedAction,
            parsed = validated,
            llmMeta = llmResponse,
            resolvedRolls = emptyList(),
        )
    }

    suspend fun executePendingRollsOnly(pendingSession: PendingRollSession): List<ResolvedRollEntry> {
        val campaign = db.campaignDao().getCampaign(pendingSession.campaignId) ?: return emptyList()
        val playerChar = db.characterDao().getPlayerCharacter(pendingSession.campaignId) ?: return emptyList()
        val rulesEngine = buildRulesEngine(campaign)
        val sheet = deltaApplier.toSheetState(playerChar)
        val nowMs = System.currentTimeMillis()
        return pendingSession.pendingRolls.map { req ->
            val outcome = rulesEngine.rollCheck(
                sheet = sheet,
                statCode = req.request.stat,
                skillId = req.request.skill,
                dc = req.request.dc,
                requestedAdvantage = req.advantageMode,
            )
            val log = RollLogEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaign.id,
                turnId = null,
                turnIndex = pendingSession.turnIndex,
                requestId = req.request.id,
                kind = req.request.kind,
                expression = outcome.rollResult.expression,
                individualRollsJson = intListAdapter.toJson(outcome.rollResult.outcomes.map { it.value }),
                modifier = outcome.modifierApplied,
                total = outcome.rollResult.total,
                dc = outcome.dc,
                success = outcome.success,
                advantageMode = req.advantageMode.name,
                reason = req.request.why,
                createdAtEpochMs = nowMs,
            )
            ResolvedRollEntry(req.request, outcome, log)
        }
    }

    suspend fun resolveRollsAndCommit(
        pendingSession: PendingRollSession,
        preRolledEntries: List<ResolvedRollEntry>? = null,
        onNarrationStream: ((String) -> Unit)? = null,
    ): TurnStepResult {
        val campaign = db.campaignDao().getCampaign(pendingSession.campaignId)
            ?: return TurnStepResult.DeferredFailure("Campanha não encontrada.", emptyList())
        db.characterDao().getPlayerCharacter(pendingSession.campaignId)
            ?: return TurnStepResult.DeferredFailure("Ficha do personagem não encontrada.", emptyList())
        val prefs = preferencesDataStore.preferences.first()
        val resolved = preRolledEntries?.takeIf { it.isNotEmpty() } ?: executePendingRollsOnly(pendingSession)

        val rollsSummary = buildString {
            appendLine("Resultados reais rolados pelo aplicativo (NÃO invente outros números):")
            resolved.forEach { entry ->
                val diceVals = entry.outcome.rollResult.outcomes.joinToString(",") { it.value.toString() }
                val verdict = when (entry.outcome.success) {
                    true -> "SUCESSO"
                    false -> "FALHA"
                    null -> "RESULTADO"
                }
                val dcStr = entry.outcome.dc?.let { " vs CD $it" }.orEmpty()
                appendLine("- [${entry.request.id}] ${entry.request.why}: dados=[$diceVals] mod=${entry.outcome.modifierApplied} total=${entry.outcome.rollResult.total}$dcStr -> $verdict")
            }
            appendLine()
            appendLine("Narração inicial antes das rolagens:")
            appendLine(pendingSession.initialNarration)
            appendLine()
            appendLine("Agora narre APENAS o desfecho a partir desses resultados e emita $PROTOCOL_DELIMITER com deltas e suggestions (com rolls: []).")
        }

        val snapshot = loadContextSnapshot(
            campaign = campaign,
            nextTurnIndex = pendingSession.turnIndex,
            playerAction = pendingSession.playerAction,
            narrationWordLimit = prefs.narrationWordLimit,
            injectedOracleNote = null,
        )

        val streamAccumulator = StringBuilder()
        val secondOutcome = providerRouter.execute(
            campaignId = campaign.id,
            sessionId = pendingSession.sessionId,
            turnId = null,
            taskRole = TaskRole.OUTCOME,
            onStreamDelta = onNarrationStream?.let { emit ->
                { delta: String ->
                    streamAccumulator.append(delta)
                    val clean = extractStreamableProse(streamAccumulator.toString())
                    if (clean.isNotEmpty()) emit(clean)
                }
            },
        ) { caps, shrinkFactor ->
            buildLlmPayload(
                snapshot = snapshot,
                taskRole = TaskRole.OUTCOME,
                tier = prefs.costTier,
                caps = caps,
                shrinkFactor = shrinkFactor,
                extraUserAppendix = rollsSummary,
            )
        }

        val llmResponse = when (secondOutcome) {
            is RouterOutcome.AllFailed -> {
                return TurnStepResult.DeferredFailure(secondOutcome.lastErrorPtBr, secondOutcome.warnings)
            }
            is RouterOutcome.Success -> secondOutcome.response
        }

        val validated = validateWithRepairAndScribe(
            campaignId = campaign.id,
            sessionId = pendingSession.sessionId,
            rawText = llmResponse.text,
        ) ?: return TurnStepResult.DeferredFailure(
            errorPtBr = "Não foi possível validar o desfecho estruturado.",
            warnings = emptyList(),
        )

        return commitValidatedTurn(
            campaign = campaign,
            sessionId = pendingSession.sessionId,
            turnIndex = pendingSession.turnIndex,
            playerAction = pendingSession.playerAction,
            parsed = validated,
            llmMeta = llmResponse,
            resolvedRolls = resolved,
        )
    }

    suspend fun regenerateLastTurnKeepingRolls(
        campaignId: String,
        onNarrationStream: ((String) -> Unit)? = null,
    ): TurnStepResult {
        val latestIndex = db.campaignDao().getLatestActiveTurnIndex(campaignId)
        if (latestIndex <= 0) {
            return TurnStepResult.DeferredFailure("Nenhum turno ativo para regenerar.", emptyList())
        }
        val lastTurn = db.campaignDao().getRecentActiveTurns(campaignId, 1).firstOrNull()
            ?: return TurnStepResult.DeferredFailure("Último turno não encontrado.", emptyList())
        val existingRolls = db.characterDao().observeRecentRolls(campaignId, 20).first()
            .filter { it.turnId == lastTurn.id || it.turnIndex == lastTurn.turnIndex }

        campaignRepository.rewindToTurn(campaignId, latestIndex - 1)

        return if (existingRolls.isEmpty()) {
            submitPlayerAction(campaignId, lastTurn.playerAction, onNarrationStream = onNarrationStream)
        } else {
            val resolvedReuse = existingRolls.map { log ->
                val diceVals = try {
                    intListAdapter.fromJson(log.individualRollsJson).orEmpty()
                } catch (_: Throwable) {
                    listOf(log.total - log.modifier)
                }
                val rollResult = com.example.domain.dice.DiceRollResult(
                    expression = log.expression,
                    advantageMode = parseAdvantage(log.advantageMode),
                    outcomes = diceVals.map { com.example.domain.dice.DieOutcome(20, it) },
                    flatModifier = log.modifier,
                    total = log.total,
                    isNatural20 = diceVals.firstOrNull() == 20,
                    isNatural1 = diceVals.firstOrNull() == 1,
                )
                val req = RollRequestDto(
                    id = log.requestId,
                    kind = log.kind,
                    stat = null,
                    skill = null,
                    dc = log.dc,
                    adv = log.advantageMode,
                    why = log.reason,
                )
                ResolvedRollEntry(
                    request = req,
                    outcome = com.example.domain.rules.CheckOutcome(
                        rollResult = rollResult,
                        modifierApplied = log.modifier,
                        dc = log.dc,
                        success = log.success,
                        margin = log.dc?.let { log.total - it },
                    ),
                    logEntity = log.copy(id = UUID.randomUUID().toString(), turnId = null),
                )
            }
            val pending = PendingRollSession(
                campaignId = campaignId,
                sessionId = lastTurn.sessionId,
                turnIndex = latestIndex,
                playerAction = lastTurn.playerAction,
                initialNarration = "(Regenerando resposta mantendo as rolagens já feitas)",
                providerSwitched = false,
                pendingRolls = emptyList(),
            )
            resolveRollsAndCommit(pending, preRolledEntries = resolvedReuse, onNarrationStream = onNarrationStream)
        }
    }

    private suspend fun commitValidatedTurn(
        campaign: CampaignEntity,
        sessionId: String,
        turnIndex: Int,
        playerAction: String,
        parsed: ParsedMasterResponse,
        llmMeta: LlmResponse,
        resolvedRolls: List<ResolvedRollEntry>,
    ): TurnStepResult {
        val nowMs = System.currentTimeMillis()
        val playerChar = db.characterDao().getPlayerCharacter(campaign.id)
        val inventory = playerChar?.let { db.characterDao().getInventoryForCharacter(it.id) }.orEmpty()
        val activeFacts = loadCanonicalFacts(campaign.id)
        val entities = db.worldDao().getEntities(campaign.id)
        val clocks = db.worldDao().getActiveClocks(campaign.id)
        val relations = db.worldDao().getRelations(campaign.id)
        val rulesEngine = buildRulesEngine(campaign)

        val (bundle, invariantWarnings) = deltaApplier.buildCommittedBundle(
            campaign = campaign,
            sessionId = sessionId,
            turnIndex = turnIndex,
            playerAction = playerAction,
            parsed = parsed,
            llmMeta = llmMeta,
            playerCharacter = playerChar,
            currentInventory = inventory,
            activeFacts = activeFacts,
            entities = entities,
            clocks = clocks,
            relations = relations,
            rulesEngine = rulesEngine,
            resolvedRolls = resolvedRolls,
            nowMs = nowMs,
        )

        campaignRepository.commitTurnAtomically(bundle)

        // Update session token/cost accumulator
        db.campaignDao().getActiveSession(campaign.id)?.let { session ->
            db.campaignDao().upsertSession(
                session.copy(
                    totalTokens = session.totalTokens + llmMeta.promptTokens + llmMeta.completionTokens,
                    estimatedCostUsd = session.estimatedCostUsd + llmMeta.estimatedCostUsd,
                )
            )
        }

        preferencesDataStore.clearPendingAction()

        // Step 8: background maintenance triggers on scene end or window overflow
        if (parsed.payload.scene.end || turnIndex % 10 == 0) {
            maintenanceCoordinator?.scheduleCompactionIfNeeded(
                campaignId = campaign.id,
                sessionId = sessionId,
                sceneEnded = parsed.payload.scene.end,
                sceneSummaryHint = parsed.payload.scene.summary,
                currentTurnIndex = turnIndex,
            )
        }

        return TurnStepResult.Committed(
            turnIndex = turnIndex,
            narration = parsed.narration,
            suggestions = parsed.payload.suggestions,
            rollsExecuted = resolvedRolls,
            providerLabel = llmMeta.providerType.displayName,
            modelId = llmMeta.modelId,
            totalTokens = llmMeta.promptTokens + llmMeta.completionTokens,
            latencyMs = llmMeta.latencyMs,
            warnings = invariantWarnings,
            sceneEnded = parsed.payload.scene.end,
        )
    }

    private suspend fun validateWithRepairAndScribe(
        campaignId: String,
        sessionId: String,
        rawText: String,
    ): ParsedMasterResponse? {
        when (val first = protocolValidator.parseAndValidate(rawText)) {
            is ProtocolValidationResult.Valid -> return first.response
            is ProtocolValidationResult.Invalid -> {
                // Attempt 1 repair call
                val repairPrompt = protocolValidator.buildRepairPrompt(first)
                val repairRes = providerRouter.execute(campaignId, sessionId, null, TaskRole.REPAIR) { _, _ ->
                    LlmRequestPayload(
                        taskRole = TaskRole.REPAIR,
                        systemPromptPrefix = "Você corrige apenas o formato JSON estruturado mantendo a narração.",
                        dynamicMemoryContext = "",
                        historyMessages = emptyList(),
                        userPrompt = "${first.narrationOnly}\n\n$repairPrompt",
                        maxOutputTokens = 700,
                        temperature = 0.2,
                    )
                }
                if (repairRes is RouterOutcome.Success) {
                    val reparsed = protocolValidator.parseAndValidate(repairRes.response.text)
                    if (reparsed is ProtocolValidationResult.Valid) return reparsed.response
                }

                // Plan B: cheap Scribe extracts structured state from narration
                val scribePrompt = """
                    Extraia o bloco estruturado a partir desta narração de RPG.
                    Mantenha a narração intacta antes de $PROTOCOL_DELIMITER e gere o JSON válido depois.
                    Narração:
                    ${first.narrationOnly}
                """.trimIndent()
                val scribeRes = providerRouter.execute(campaignId, sessionId, null, TaskRole.SCRIBE) { _, _ ->
                    LlmRequestPayload(
                        taskRole = TaskRole.SCRIBE,
                        systemPromptPrefix = "Você é o Escriba. Converta a narração no protocolo exato separado por $PROTOCOL_DELIMITER.",
                        dynamicMemoryContext = "",
                        historyMessages = emptyList(),
                        userPrompt = scribePrompt,
                        maxOutputTokens = 600,
                        temperature = 0.1,
                    )
                }
                if (scribeRes is RouterOutcome.Success) {
                    val scribed = protocolValidator.parseAndValidate(scribeRes.response.text)
                    if (scribed is ProtocolValidationResult.Valid) return scribed.response
                }

                // Safe fallback if model returned prose only without state changes
                if (first.narrationOnly.isNotBlank()) {
                    return ParsedMasterResponse(
                        narration = first.narrationOnly,
                        payload = com.example.domain.protocol.StructuredTurnPayload(),
                        rawJson = "{}",
                    )
                }
                return null
            }
        }
    }

    private suspend fun loadContextSnapshot(
        campaign: CampaignEntity,
        nextTurnIndex: Int,
        playerAction: String,
        narrationWordLimit: Int,
        injectedOracleNote: String?,
    ): ContextInput {
        val playerChar = db.characterDao().getPlayerCharacter(campaign.id)
        val sheet = playerChar?.let { deltaApplier.toSheetState(it) }
            ?: com.example.domain.rules.CharacterSheetState(
                id = "temp",
                name = "Aventureiro",
                level = 1,
                hpCurrent = 12,
                hpMax = 12,
                baseDefense = 10,
                stressCurrent = 0,
                stressMax = 10,
                attributes = mapOf("FOR" to 10, "DES" to 10, "CON" to 10, "INT" to 10, "SAB" to 10, "CAR" to 10),
                proficientSkills = emptySet(),
                wounds = emptyList(),
                conditions = emptySet(),
                gold = 0,
            )
        val inventory = playerChar?.let { db.characterDao().getInventoryForCharacter(it.id) }.orEmpty()
            .map {
                InventoryEntry(
                    id = it.id,
                    name = it.name,
                    quantity = it.quantity,
                    unitWeight = it.unitWeight,
                    container = ItemContainer.fromRaw(it.containerId),
                    slots = it.slots,
                    isEquipped = it.isEquipped,
                    category = ItemCategory.fromRaw(it.category),
                    equipSlot = EquipSlot.fromRaw(it.equipSlot),
                    valueCp = it.valueCp,
                )
            }
        val rulesEngine = buildRulesEngine(campaign)
        val encumbrance = rulesEngine.computeEncumbrance(sheet, inventory)
        val encumbranceSummary = if (inventory.isEmpty()) {
            null
        } else {
            val weightText = "${"%.1f".format(encumbrance.totalWeight)}/${"%.0f".format(encumbrance.maxWeight)}kg"
            val slotsText = "${"%.1f".format(encumbrance.carriedSlots)}/${encumbrance.maxSlots}esp"
            if (encumbrance.isOverburdened) "$weightText|$slotsText SOBRECARGA" else "$weightText|$slotsText"
        }
        val relevantInventoryIds = campaignRepository.searchInventoryIds(campaign.id, playerAction).toSet()

        val combatEntity = db.characterDao().getCombatState(campaign.id)
        val combatState = combatEntity?.takeIf { it.isActive }?.let { ce ->
            val combatants = try {
                combatantListAdapter.fromJson(ce.combatantsJson).orEmpty()
            } catch (_: Throwable) {
                emptyList()
            }
            CombatTrackerState(
                isActive = ce.isActive,
                roundNumber = ce.roundNumber,
                activeIndex = ce.activeCombatantIndex,
                combatants = combatants,
            )
        }

        val activeFacts = loadCanonicalFacts(campaign.id)
        val entities = db.worldDao().getEntities(campaign.id)
        val ftsScores = campaignRepository.searchEntityScores(campaign.id, playerAction)
        val loreCandidates = entities.map { rec ->
            LorebookCandidate(
                id = rec.id,
                kind = rec.kind,
                name = rec.name,
                summaryCard = rec.cardJson.take(240),
                ftsRelevance = ftsScores[rec.id] ?: 0.0,
                lastSeenTurnIndex = rec.lastSeenTurnIndex,
                importance = rec.importance,
                isPinned = rec.isPinned,
                isAlive = rec.isAlive,
                aliases = campaignRepository.parseJsonStringList(rec.aliasesJson),
            )
        }
        val clocks = db.worldDao().getActiveClocks(campaign.id).map {
            ContextClockEntry(it.id, it.title, it.currentSegments, it.maxSegments, it.visibility)
        }
        val relations = db.worldDao().getRelations(campaign.id).map {
            ContextRelationEntry(it.npcEntityId, it.npcName, it.attitudeScore, it.trustNotes)
        }
        val summaries = (
            db.campaignDao().getLatestSummariesByTier(campaign.id, "CAMPAIGN", 1) +
                db.campaignDao().getLatestSummariesByTier(campaign.id, "SESSION", 2) +
                db.campaignDao().getLatestSummariesByTier(campaign.id, "SCENE", 3)
            ).map {
            ContextSummaryEntry(
                tier = it.tier,
                fromTurn = it.fromTurnIndex,
                toTurn = it.toTurnIndex,
                text = it.content,
                openHooks = campaignRepository.parseJsonStringList(it.openHooksJson),
            )
        }
        val recentTurns = db.campaignDao().getRecentActiveTurns(campaign.id, 12)
            .sortedBy { it.turnIndex }
            .map { ContextTurnEntry(it.turnIndex, it.playerAction, it.narration) }

        val enabledModules = campaignRepository.parseJsonStringList(campaign.enabledRuleModulesJson)
        val linesAndVeils = campaignRepository.parseJsonStringList(campaign.linesAndVeilsJson)
        val toneProfile = CampaignProfileCodecs.parseTone(campaign.toneProfileJson)
        val pillars = CampaignProfileCodecs.parsePillars(campaign.pillarsJson)
        val safetyConfig = CampaignProfileCodecs.parseSafety(campaign.safetyConfigJson, linesAndVeils)
        val askLevel = AskLevel.fromRaw(campaign.askLevel)
        val activeParticipantIds = entities
            .filter { it.kind == "NPC" && it.lastSeenTurnIndex >= (nextTurnIndex - 3).coerceAtLeast(0) }
            .map { it.id }
            .toSet()

        return ContextInput(
            campaignTitle = campaign.title,
            genreTone = campaign.genreTone,
            lethalityLevel = campaign.lethalityLevel,
            playStyle = campaign.playStyle,
            linesAndVeils = linesAndVeils,
            campaignBible = campaign.campaignBible,
            styleGuide = campaign.styleGuide,
            activeRuleModulesLabel = enabledModules.joinToString(", "),
            narrationWordLimit = narrationWordLimit,
            currentTurnIndex = nextTurnIndex,
            worldTimeFormatted = formatWorldTime(campaign.worldTimeMinutes),
            currentLocationId = campaign.currentLocationId,
            currentLocationName = campaign.currentLocationName,
            sceneParticipantIds = activeParticipantIds,
            playerAction = playerAction,
            playerSheet = sheet,
            inventory = inventory,
            combatState = combatState,
            activeClocks = clocks,
            relations = relations,
            canonicalFacts = activeFacts,
            loreCandidates = loreCandidates,
            summaries = summaries,
            recentTurns = recentTurns,
            injectedRandomnessNote = injectedOracleNote,
            providerSwitched = campaign.lastProviderId != null,
            toneProfile = toneProfile,
            pillars = pillars,
            safetyConfig = safetyConfig,
            askLevel = askLevel,
            houseRules = campaign.houseRules,
            relevantInventoryIds = relevantInventoryIds,
            encumbranceSummary = encumbranceSummary,
        )
    }

    private fun buildLlmPayload(
        snapshot: ContextInput,
        taskRole: TaskRole,
        tier: CostTier,
        caps: ModelCapabilities,
        shrinkFactor: Double,
        extraUserAppendix: String?,
    ): LlmRequestPayload {
        val maxInput = (tier.inputBudgetTokens * shrinkFactor).toInt().coerceAtLeast(1_200)
        val built = contextBuilder.build(
            input = snapshot,
            budget = TokenBudgetConfig(maxInputTokens = maxInput),
            capabilities = ProviderCapabilityProfile(
                maxContextTokens = caps.maxContextTokens,
                maxOutputTokens = caps.maxOutputTokens,
                supportsSystemRole = caps.supportsSystemRole,
                supportsPromptCacheControl = caps.supportsPromptCacheControl,
            ),
        )
        val userPrompt = if (extraUserAppendix.isNullOrBlank()) {
            built.userActionMessage
        } else {
            "${built.userActionMessage}\n\n$extraUserAppendix"
        }
        val dynamic = listOf(built.dynamicStateAndMemory, built.recentTurnsBlock)
            .filter { it.isNotBlank() }
            .joinToString("\n\n")

        return LlmRequestPayload(
            taskRole = taskRole,
            systemPromptPrefix = built.stableSystemPrefix,
            dynamicMemoryContext = dynamic,
            historyMessages = emptyList(),
            userPrompt = userPrompt,
            maxOutputTokens = tier.maxOutputTokens.coerceAtMost(caps.maxOutputTokens),
            temperature = if (taskRole == TaskRole.OUTCOME) 0.65 else 0.80,
        )
    }

    private suspend fun loadCanonicalFacts(campaignId: String): List<CanonicalFact> {
        return db.worldDao().getActiveFacts(campaignId).map { entity: FactEntity ->
            CanonicalFact(
                id = entity.id,
                subject = entity.subject,
                predicate = entity.predicate,
                objectValue = entity.objectValue,
                importance = entity.importance,
                visibility = if (entity.visibility == FactVisibility.DM_ONLY.name) {
                    FactVisibility.DM_ONLY
                } else {
                    FactVisibility.PLAYER_KNOWN
                },
                knownBy = campaignRepository.parseJsonStringList(entity.knownByJson).toSet(),
                status = if (entity.status == FactStatus.SUPERSEDED.name) {
                    FactStatus.SUPERSEDED
                } else {
                    FactStatus.ACTIVE
                },
                supersedesFactId = entity.supersedesFactId,
                supersedeReason = entity.supersedeReason,
                originTurnIndex = entity.originTurnIndex,
            )
        }
    }

    private suspend fun buildRulesEngine(campaign: CampaignEntity): RulesEngine {
        val packEntity = db.characterDao().getRulesetPack(campaign.rulesetPackId)
        val ruleset = packEntity?.let {
            val res = rulesetLoader.parseAndValidate(it.jsonContent)
            (res as? com.example.domain.rules.RulesetLoadResult.Success)?.ruleset
        } ?: rulesetLoader.loadDefault()
        val enabled = campaignRepository.parseJsonStringList(campaign.enabledRuleModulesJson)
            .ifEmpty { RuleModuleFlag.entries.map { it.id } }
            .toSet()
        return RulesEngine(ruleset, enabled, diceEngine)
    }

    private fun parseAdvantage(raw: String?): AdvantageMode = when (raw?.uppercase()?.trim()) {
        "ADV", "ADVANTAGE", "VANTAGEM" -> AdvantageMode.ADVANTAGE
        "DIS", "DISADVANTAGE", "DESVANTAGEM" -> AdvantageMode.DISADVANTAGE
        else -> AdvantageMode.NORMAL
    }

    private fun formatWorldTime(totalMinutes: Long): String {
        val day = (totalMinutes / 1440L) + 1L
        val rem = totalMinutes % 1440L
        val hour = (rem / 60L).toString().padStart(2, '0')
        val min = (rem % 60L).toString().padStart(2, '0')
        return "Dia $day, $hour:$min"
    }

    internal fun extractStreamableProse(accumulated: String): String {
        val stripped = ReasoningStripper.strip(accumulated)
        val fullDelimiterIdx = stripped.indexOf(PROTOCOL_DELIMITER)
        val beforeDelimiter = if (fullDelimiterIdx >= 0) {
            stripped.substring(0, fullDelimiterIdx)
        } else {
            val partialDashIdx = stripped.lastIndexOf("---")
            if (partialDashIdx >= 0 && stripped.length - partialDashIdx <= PROTOCOL_DELIMITER.length) {
                val tail = stripped.substring(partialDashIdx)
                if (PROTOCOL_DELIMITER.startsWith(tail)) {
                    stripped.substring(0, partialDashIdx)
                } else {
                    stripped
                }
            } else {
                stripped
            }
        }
        return beforeDelimiter.trim()
    }
}
