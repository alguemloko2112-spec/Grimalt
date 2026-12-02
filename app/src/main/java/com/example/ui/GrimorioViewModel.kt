package com.example.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.db.entities.CombatStateEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.PlayerNoteEntity
import com.example.data.db.entities.RandomTableEntity
import com.example.data.db.entities.RollLogEntity
import com.example.data.db.entities.RulesetPackEntity
import com.example.data.prefs.CostTier
import com.example.di.AppContainer
import com.example.domain.dice.AdvantageMode
import com.example.domain.llm.ProviderType
import com.example.domain.orchestrator.IntervalKind
import com.example.domain.orchestrator.SessionZeroConfig
import com.example.domain.orchestrator.TurnStepResult
import com.example.domain.prompts.AskLevel
import com.example.domain.prompts.CampaignProfileCodecs
import com.example.domain.prompts.PillarScores
import com.example.domain.prompts.PlayStyleProfile
import com.example.domain.prompts.SafetyConfig
import com.example.domain.prompts.ToneProfile
import com.example.domain.random.AntiRepeatMode
import com.example.domain.random.RandomTableCategory
import com.example.domain.random.RandomTableCodec
import com.example.domain.random.RandomTableEntry
import com.example.domain.random.RandomTableJsonTransfer
import com.example.domain.random.TableDieType
import com.example.domain.rules.CombatantEntry
import com.example.domain.rules.CurrencyCodec
import com.example.domain.rules.CurrencyPurse
import com.example.domain.rules.EquipSlot
import com.example.domain.rules.InventoryEntry
import com.example.domain.rules.ItemCategory
import com.example.domain.rules.ItemContainer
import com.example.domain.rules.RuleModuleFlag
import com.example.domain.rules.RulesEngine
import com.example.domain.rules.RulesetLoadResult
import com.squareup.moshi.Types
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class GrimorioViewModel(
    private val container: AppContainer,
) : ViewModel() {

    private val _uiState = MutableStateFlow(GrimorioUiState())
    val uiState: StateFlow<GrimorioUiState> = _uiState.asStateFlow()

    private val repo = container.campaignRepository
    private val db = container.database
    private val moshi = container.moshi
    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )
    private var rollCounter = 0L

    init {
        viewModelScope.launch {
            repo.ensureBuiltInRulesetSeeded()
            container.randomTableService.ensureBuiltInTablesSeeded()
        }

        // Global feeds: campaigns, keys, call logs, ruleset packs, preferences
        viewModelScope.launch {
            combine(
                repo.observeCampaigns(),
                container.providerKeyRepository.observeAllKeys(),
                container.providerKeyRepository.observeCallLogs(),
                db.characterDao().observeRulesetPacks(),
                container.preferencesDataStore.preferences,
            ) { campaigns, keys, callLogs, packs, prefs ->
                val resolvedActive = campaigns.firstOrNull { it.id == prefs.activeCampaignId }
                    ?: campaigns.firstOrNull()
                if (resolvedActive != null && prefs.activeCampaignId != resolvedActive.id) {
                    container.preferencesDataStore.updateActiveCampaignId(resolvedActive.id)
                }
                val activePackEntity = packs.firstOrNull { it.id == resolvedActive?.rulesetPackId }
                val activeRuleset = activePackEntity?.let { pack ->
                    (container.rulesetLoader.parseAndValidate(pack.jsonContent) as? RulesetLoadResult.Success)?.ruleset
                } ?: container.rulesetLoader.loadDefault()
                val enabledModules = resolvedActive?.let {
                    repo.parseJsonStringList(it.enabledRuleModulesJson).toSet()
                } ?: RuleModuleFlag.entries.map { it.id }.toSet()

                _uiState.value.copy(
                    campaigns = campaigns,
                    activeCampaign = resolvedActive,
                    providerKeys = keys,
                    callLogs = callLogs,
                    rulesetPacks = packs,
                    activeRuleset = activeRuleset,
                    enabledModules = enabledModules.ifEmpty { RuleModuleFlag.entries.map { it.id }.toSet() },
                    preferences = prefs,
                )
            }.collect { next ->
                _uiState.value = next
            }
        }

        // Active campaign-scoped reactive streams (Part 1: core campaign + character + tables + events)
        val activeCampaignIdFlow = uiState.let { flow ->
            MutableStateFlow<String?>(null).also { out ->
                viewModelScope.launch {
                    flow.collect { state ->
                        val nextId = state.activeCampaign?.id
                        if (out.value != nextId) out.value = nextId
                    }
                }
            }
        }

        viewModelScope.launch {
            activeCampaignIdFlow.flatMapLatest { campaignId ->
                if (campaignId == null) {
                    db.worldDao().observeGlobalRandomTables().flatMapLatest { tables ->
                        flowOf(Triple(emptyList<com.example.data.db.entities.TurnEntity>(), emptyList<com.example.data.db.entities.EventEntity>(), tables))
                    }
                } else {
                    combine(
                        repo.observeActiveTurns(campaignId),
                        repo.observeEvents(campaignId),
                        repo.observeRandomTables(campaignId),
                    ) { turns, events, tables ->
                        Triple(turns, events, tables)
                    }
                }
            }.collect { (turns, events, tables) ->
                val lastSuggestions = turns.lastOrNull()?.let { turn ->
                    try {
                        stringListAdapter.fromJson(turn.suggestionsJson).orEmpty()
                    } catch (_: Throwable) {
                        emptyList()
                    }
                }.orEmpty()
                _uiState.update {
                    it.copy(
                        turns = turns,
                        campaignEvents = events,
                        randomTables = tables,
                        suggestions = lastSuggestions.take(3),
                    )
                }
            }
        }

        // Active campaign-scoped reactive streams (Part 2: sheet, inventory, rolls, combat, sessions)
        viewModelScope.launch {
            activeCampaignIdFlow.flatMapLatest { campaignId ->
                if (campaignId == null) {
                    flowOf(null)
                } else {
                    combine(
                        repo.observeCharacters(campaignId),
                        repo.observeInventory(campaignId),
                        db.characterDao().observeRecentRolls(campaignId, 60),
                        db.characterDao().observeCombatState(campaignId),
                        db.campaignDao().observeSessions(campaignId),
                    ) { chars, inv, rolls, combat, sessions ->
                        CampaignCharacterBundle(chars, inv, rolls, combat, sessions)
                    }
                }
            }.collect { bundle ->
                if (bundle == null) {
                    _uiState.update {
                        it.copy(
                            playerCharacter = null,
                            playerSheet = null,
                            purse = CurrencyPurse(),
                            encumbrance = null,
                            inventory = emptyList(),
                            rollLogs = emptyList(),
                            combatState = com.example.domain.rules.CombatTrackerState(
                                isActive = false,
                                roundNumber = 1,
                                activeIndex = 0,
                                combatants = emptyList(),
                            ),
                            sessions = emptyList(),
                        )
                    }
                } else {
                    val pc = bundle.characters.firstOrNull { it.isPlayer }
                    val sheet = pc?.let { container.deltaApplier.toSheetState(it) }
                    val purse = pc?.let { CurrencyCodec.fromCharacter(it.currencyJson, it.gold) } ?: CurrencyPurse()
                    val combatParsed = bundle.combat?.let {
                        container.deltaApplier.parseCombatState(it.combatantsJson, it.isActive, it.roundNumber, it.activeCombatantIndex)
                    } ?: com.example.domain.rules.CombatTrackerState(
                        isActive = false,
                        roundNumber = 1,
                        activeIndex = 0,
                        combatants = emptyList(),
                    )
                    val ruleset = _uiState.value.activeRuleset
                    val enc = if (sheet != null) {
                        RulesEngine(ruleset, _uiState.value.enabledModules, container.diceEngine)
                            .computeEncumbrance(
                                sheet,
                                bundle.inventory.map {
                                    InventoryEntry(
                                        id = it.id,
                                        name = it.name,
                                        quantity = it.quantity,
                                        unitWeight = it.unitWeight,
                                        isEquipped = it.isEquipped,
                                        container = ItemContainer.fromRaw(it.containerId),
                                        slots = it.slots,
                                    )
                                },
                            )
                    } else null
                    _uiState.update {
                        it.copy(
                            playerCharacter = pc,
                            playerSheet = sheet,
                            purse = purse,
                            encumbrance = enc,
                            inventory = bundle.inventory,
                            rollLogs = bundle.rolls,
                            combatState = combatParsed,
                            sessions = bundle.sessions,
                        )
                    }
                }
            }
        }

        // Active campaign-scoped reactive streams (Part 3: world facts, entities, clocks, relations, summaries, notes)
        viewModelScope.launch {
            activeCampaignIdFlow.flatMapLatest { campaignId ->
                if (campaignId == null) {
                    flowOf(null)
                } else {
                    combine(
                        repo.observePlayerKnownFacts(campaignId),
                        repo.observeEntities(campaignId),
                        repo.observeClocks(campaignId),
                        db.worldDao().observeRelations(campaignId),
                        db.campaignDao().observeSummaries(campaignId),
                    ) { facts, entities, clocks, relations, summaries ->
                        CampaignWorldBundle(facts, entities, clocks, relations, summaries)
                    }
                }
            }.collect { world ->
                if (world == null) {
                    _uiState.update {
                        it.copy(
                            playerKnownFacts = emptyList(),
                            entities = emptyList(),
                            clocks = emptyList(),
                            relations = emptyList(),
                            summaries = emptyList(),
                        )
                    }
                } else {
                    _uiState.update {
                        it.copy(
                            playerKnownFacts = world.facts,
                            entities = world.entities,
                            clocks = world.clocks,
                            relations = world.relations,
                            summaries = world.summaries,
                        )
                    }
                }
            }
        }

        viewModelScope.launch {
            activeCampaignIdFlow.flatMapLatest { campaignId ->
                if (campaignId == null) flowOf(emptyList()) else db.worldDao().observePlayerNotes(campaignId)
            }.collect { notes ->
                _uiState.update { it.copy(playerNotes = notes) }
            }
        }
    }

    private data class CampaignCharacterBundle(
        val characters: List<com.example.data.db.entities.CharacterEntity>,
        val inventory: List<InventoryItemEntity>,
        val rolls: List<RollLogEntity>,
        val combat: com.example.data.db.entities.CombatStateEntity?,
        val sessions: List<com.example.data.db.entities.SessionEntity>,
    )

    private data class CampaignWorldBundle(
        val facts: List<FactEntity>,
        val entities: List<com.example.data.db.entities.GameEntityRecord>,
        val clocks: List<com.example.data.db.entities.ClockEntity>,
        val relations: List<com.example.data.db.entities.RelationEntity>,
        val summaries: List<com.example.data.db.entities.SummaryEntity>,
    )

    // --- Navigation & Shell ---

    fun selectTab(tab: GrimorioTab) {
        _uiState.update {
            if (tab == GrimorioTab.MAIS) {
                it.copy(selectedTab = tab)
            } else {
                it.copy(selectedTab = tab)
            }
        }
    }

    fun selectMaisRoute(route: MaisRoute) {
        _uiState.update { it.copy(selectedTab = GrimorioTab.MAIS, maisRoute = route) }
    }

    fun openCampanhas() = selectMaisRoute(MaisRoute.CAMPANHAS)
    fun openConfig() = selectMaisRoute(MaisRoute.CONFIG)
    fun openGuide() = selectMaisRoute(MaisRoute.GUIA)
    fun openSistema() = selectMaisRoute(MaisRoute.SISTEMA)
    fun openTabelas() = selectMaisRoute(MaisRoute.TABELAS)
    fun openMestre() = selectMaisRoute(MaisRoute.MESTRE)

    fun openSessionZero() {
        _uiState.update { it.copy(showSessionZeroWizard = true) }
    }

    fun dismissSessionZero() {
        _uiState.update { it.copy(showSessionZeroWizard = false) }
    }

    fun createCampaignFromSessionZero(config: SessionZeroConfig) {
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingTurn = true, bannerError = null) }
            try {
                val id = container.sessionZeroManager.createCampaignFromSessionZero(config)
                container.preferencesDataStore.updateActiveCampaignId(id)
                _uiState.update {
                    it.copy(
                        isProcessingTurn = false,
                        showSessionZeroWizard = false,
                        selectedTab = GrimorioTab.MESA,
                        maisRoute = MaisRoute.HUB,
                        statusMessage = "Crônica '${config.campaignTitle}' iniciada!",
                    )
                }
            } catch (t: Throwable) {
                _uiState.update {
                    it.copy(
                        isProcessingTurn = false,
                        bannerError = "Falha ao criar campanha: ${t.message ?: "erro interno"}",
                    )
                }
            }
        }
    }

    fun createQuickDemoCampaign() {
        createCampaignFromSessionZero(
            SessionZeroConfig(
                campaignTitle = "As Brumas de Valéria",
                genreTone = "Fantasia Sombria",
                settingPremise = "Um antigo porto sitiado por nevoeiros sobrenaturais onde facções disputam relíquias esquecidas.",
                lethalityLevel = "STANDARD",
                playStyle = "BALANCED",
                linesAndVeils = listOf("Violência sexual", "Abuso contra crianças"),
                aiCompanionsEnabled = false,
                characterName = "Kael",
                characterArchetype = "Patrulheiro da Vigília",
                startingLocationName = "Estalagem da Bruma",
            )
        )
    }

    fun selectCampaign(campaignId: String) {
        viewModelScope.launch {
            container.preferencesDataStore.updateActiveCampaignId(campaignId)
            _uiState.update {
                it.copy(
                    selectedTab = GrimorioTab.MESA,
                    maisRoute = MaisRoute.HUB,
                    pendingRollSession = null,
                    pendingResolvedRolls = emptyList(),
                    auditIssues = emptyList(),
                    lastRuleLookupQuery = null,
                    lastRuleLookupTopics = emptyList(),
                )
            }
        }
    }

    // --- Turn Pipeline & /regra Zero-Token Command ---

    fun submitPlayerAction(rawAction: String) {
        val trimmed = rawAction.trim()
        if (trimmed.isBlank() || _uiState.value.isProcessingTurn) return

        // Zero-token rules lookup command (/regra or /regras)
        if (trimmed.startsWith("/regra", ignoreCase = true)) {
            val query = trimmed
                .removePrefix("/regras")
                .removePrefix("/regra")
                .trim()
            val campaign = _uiState.value.activeCampaign
            val topics = container.rulesExplainer.lookupRule(
                query = query,
                ruleset = _uiState.value.activeRuleset,
                enabledModules = _uiState.value.enabledModules,
                houseRules = campaign?.houseRules.orEmpty(),
            )
            _uiState.update {
                it.copy(
                    lastRuleLookupQuery = query.ifBlank { "Resumo geral do sistema" },
                    lastRuleLookupTopics = topics.take(4),
                )
            }
            return
        }

        // Local slash commands
        if (trimmed.startsWith("/rolar ", ignoreCase = true)) {
            val expr = trimmed.removePrefix("/rolar ").trim()
            rollManual(expr, AdvantageMode.NORMAL)
            _uiState.update { it.copy(showDiceTraySheet = true) }
            return
        }
        if (trimmed.startsWith("/oraculo ", ignoreCase = true)) {
            val q = trimmed.removePrefix("/oraculo ").trim()
            consultOracle(q, com.example.domain.random.OracleLikelihood.EQUILIBRADO)
            _uiState.update { it.copy(showOracleSheet = true) }
            return
        }

        val campaign = _uiState.value.activeCampaign ?: return
        val fullAction = _uiState.value.injectedOracleNote?.let { note ->
            "$trimmed\n[Oráculo/Tabela: $note]"
        } ?: trimmed

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessingTurn = true,
                    streamingNarration = "",
                    bannerError = null,
                    injectedOracleNote = null,
                    lastRuleLookupQuery = null,
                    lastRuleLookupTopics = emptyList(),
                )
            }
            val result = container.turnOrchestrator.submitPlayerAction(
                campaignId = campaign.id,
                playerAction = fullAction,
                onNarrationStream = { liveProse ->
                    _uiState.update { it.copy(streamingNarration = liveProse) }
                },
            )
            handleTurnResult(result)
        }
    }

    fun clearRuleLookup() {
        _uiState.update { it.copy(lastRuleLookupQuery = null, lastRuleLookupTopics = emptyList()) }
    }

    fun resolvePendingRolls() {
        val pending = _uiState.value.pendingRollSession ?: return
        viewModelScope.launch {
            val resolved = container.turnOrchestrator.executePendingRollsOnly(pending)
            _uiState.update { it.copy(pendingResolvedRolls = resolved) }
        }
    }

    fun confirmPendingRollsToMaster() {
        val pending = _uiState.value.pendingRollSession ?: return
        val resolved = _uiState.value.pendingResolvedRolls
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isProcessingTurn = true,
                    showDiceTraySheet = false,
                    streamingNarration = "",
                )
            }
            val result = container.turnOrchestrator.resolveRollsAndCommit(
                pendingSession = pending,
                preRolledEntries = resolved.takeIf { it.isNotEmpty() },
                onNarrationStream = { live ->
                    _uiState.update { it.copy(streamingNarration = live) }
                },
            )
            handleTurnResult(result)
        }
    }

    private fun handleTurnResult(result: TurnStepResult) {
        when (result) {
            is TurnStepResult.Committed -> {
                _uiState.update {
                    it.copy(
                        isProcessingTurn = false,
                        streamingNarration = "",
                        pendingRollSession = null,
                        pendingResolvedRolls = emptyList(),
                        suggestions = result.suggestions.take(3),
                    )
                }
            }
            is TurnStepResult.AwaitingPlayerRolls -> {
                _uiState.update {
                    it.copy(
                        isProcessingTurn = false,
                        streamingNarration = "",
                        pendingRollSession = result.pending,
                        pendingResolvedRolls = emptyList(),
                        showDiceTraySheet = true,
                    )
                }
            }
            is TurnStepResult.DeferredFailure -> {
                _uiState.update {
                    it.copy(
                        isProcessingTurn = false,
                        streamingNarration = "",
                        bannerError = result.errorPtBr,
                    )
                }
            }
        }
    }

    // --- Dice Tray ---

    fun rollManual(expression: String, advantage: AdvantageMode = AdvantageMode.NORMAL) {
        try {
            val res = container.diceEngine.roll(expression, advantage)
            rollCounter += 1L
            _uiState.update {
                it.copy(
                    manualRollDisplay = UiManualRollDisplay(
                        title = "Rolagem Livre",
                        expression = res.expression,
                        diceValues = res.outcomes.map { o -> o.value },
                        modifier = res.flatModifier,
                        total = res.total,
                        dc = null,
                        success = null,
                        isCrit20 = res.isNatural20,
                        isCrit1 = res.isNatural1,
                        rollCountToken = rollCounter,
                    ),
                    bannerError = null,
                )
            }
        } catch (t: Throwable) {
            _uiState.update { it.copy(bannerError = t.message ?: "Expressão de dado inválida.") }
        }
    }

    fun openDiceTray() {
        _uiState.update { it.copy(showDiceTraySheet = true) }
    }

    fun dismissDiceTray() {
        _uiState.update { it.copy(showDiceTraySheet = false) }
    }

    // --- Quick Bag Sheet ("O que carrego") ---

    fun openQuickBagSheet() {
        _uiState.update { it.copy(showQuickBagSheet = true) }
    }

    fun dismissQuickBagSheet() {
        _uiState.update { it.copy(showQuickBagSheet = false) }
    }

    // --- Roll Math Breakdown ---

    fun explainRollLog(log: RollLogEntity) {
        val explanation = container.rulesExplainer.explainRollLog(
            log = log,
            sheet = _uiState.value.playerSheet,
            ruleset = _uiState.value.activeRuleset,
        )
        _uiState.update { it.copy(selectedRollExplanation = explanation) }
    }

    fun dismissRollExplanation() {
        _uiState.update { it.copy(selectedRollExplanation = null) }
    }

    // --- Oracle & Editable Random Tables (Módulo 2) ---

    fun openOracleSheet() {
        _uiState.update { it.copy(showOracleSheet = true) }
    }

    fun dismissOracleSheet() {
        _uiState.update { it.copy(showOracleSheet = false) }
    }

    fun consultOracle(question: String, likelihood: com.example.domain.random.OracleLikelihood) {
        val res = container.randomTablesAndOracle.consultOracle(question, likelihood)
        _uiState.update { it.copy(lastOracleResult = res) }
    }

    fun drawFromTable(category: RandomTableCategory, cultureOrBiome: String = "Geral") {
        viewModelScope.launch {
            val res = container.randomTableService.drawForContext(
                category = category,
                locationOrBiomeHint = cultureOrBiome,
                campaignId = _uiState.value.activeCampaign?.id,
            )
            _uiState.update {
                it.copy(
                    lastTableEntry = res.entry,
                    lastTableDraw = res,
                )
            }
        }
    }

    fun drawFromTableById(tableId: String) {
        viewModelScope.launch {
            container.randomTableService.drawFromTable(tableId)
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            lastTableEntry = res.entry,
                            lastTableDraw = res,
                            bannerError = null,
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(bannerError = err.message ?: "Erro ao sortear da tabela.") }
                }
        }
    }

    fun customizeBuiltInTable(tableId: String) {
        viewModelScope.launch {
            val copy = container.randomTableService.customizeBuiltInCopy(
                builtInTableId = tableId,
                campaignId = _uiState.value.activeCampaign?.id,
            )
            if (copy != null) {
                _uiState.update { it.copy(statusMessage = "Cópia editável criada: ${copy.title}") }
            }
        }
    }

    fun restoreBuiltInTableDefault(tableId: String) {
        viewModelScope.launch {
            val restored = container.randomTableService.restoreBuiltInDefault(tableId)
            if (restored != null) {
                _uiState.update { it.copy(statusMessage = "Tabela restaurada para o padrão embutido.") }
            }
        }
    }

    fun createCustomTable(
        title: String,
        category: RandomTableCategory,
        cultureOrBiome: String,
        scopeToActiveCampaign: Boolean,
        dieType: TableDieType,
        entries: List<RandomTableEntry>,
    ) {
        viewModelScope.launch {
            val created = container.randomTableService.createCustomTable(
                title = title,
                category = category,
                cultureOrBiome = cultureOrBiome,
                campaignId = if (scopeToActiveCampaign) _uiState.value.activeCampaign?.id else null,
                dieType = dieType,
                entries = entries,
            )
            _uiState.update { it.copy(statusMessage = "Tabela '${created.title}' salva.") }
        }
    }

    fun duplicateTable(tableId: String) {
        viewModelScope.launch {
            val copy = container.randomTableService.duplicateTable(tableId, _uiState.value.activeCampaign?.id)
            if (copy != null) {
                _uiState.update { it.copy(statusMessage = "Tabela duplicada: ${copy.title}") }
            }
        }
    }

    fun saveCustomTable(updated: RandomTableEntity) {
        viewModelScope.launch {
            container.randomTableService.saveTable(updated)
            _uiState.update { it.copy(statusMessage = "Tabela '${updated.title}' atualizada.") }
        }
    }

    fun updateTableConfig(
        tableId: String,
        dieType: TableDieType,
        antiRepeatMode: AntiRepeatMode,
        antiRepeatWindow: Int,
    ) {
        viewModelScope.launch {
            container.randomTableService.updateTableConfig(tableId, dieType, antiRepeatMode, antiRepeatWindow)
            _uiState.update { it.copy(statusMessage = "Configuração anti-repetição atualizada.") }
        }
    }

    fun clearTableHistory(tableId: String) {
        viewModelScope.launch {
            container.randomTableService.clearHistory(tableId)
            _uiState.update { it.copy(statusMessage = "Histórico da tabela zerado.") }
        }
    }

    fun deleteCustomTable(tableId: String) {
        viewModelScope.launch {
            val ok = container.randomTableService.deleteTable(tableId)
            if (ok) {
                _uiState.update { it.copy(statusMessage = "Tabela removida.") }
            }
        }
    }

    fun importRandomTablesFile(rawContent: String, isCsv: Boolean) {
        viewModelScope.launch {
            val activeCampaignId = _uiState.value.activeCampaign?.id
            if (isCsv) {
                val entries = RandomTableCodec.importCsv(rawContent)
                if (entries.isEmpty()) {
                    _uiState.update { it.copy(bannerError = "Nenhuma entrada válida encontrada no CSV.") }
                    return@launch
                }
                container.randomTableService.createCustomTable(
                    title = "Tabela Importada (CSV)",
                    category = RandomTableCategory.RANDOM_EVENT,
                    cultureOrBiome = "Geral",
                    campaignId = activeCampaignId,
                    entries = entries,
                )
                _uiState.update { it.copy(statusMessage = "Tabela importada com ${entries.size} entradas!") }
            } else {
                val transfer = RandomTableCodec.importJson(rawContent)
                if (transfer == null || transfer.entries.isEmpty()) {
                    _uiState.update { it.copy(bannerError = "JSON de tabela aleatória inválido ou vazio.") }
                    return@launch
                }
                val category = runCatching { RandomTableCategory.valueOf(transfer.category) }
                    .getOrDefault(RandomTableCategory.RANDOM_EVENT)
                container.randomTableService.createCustomTable(
                    title = transfer.title.ifBlank { "Tabela Importada" },
                    category = category,
                    cultureOrBiome = transfer.cultureOrBiome.ifBlank { "Geral" },
                    campaignId = activeCampaignId,
                    dieType = TableDieType.fromRaw(transfer.dieType),
                    antiRepeatMode = AntiRepeatMode.fromRaw(transfer.antiRepeatMode),
                    antiRepeatWindow = transfer.antiRepeatWindow,
                    entries = transfer.entries,
                )
                _uiState.update { it.copy(statusMessage = "Tabela '${transfer.title}' importada com ${transfer.entries.size} entradas!") }
            }
        }
    }

    fun exportRandomTableCsv(tableId: String): String? {
        val tbl = _uiState.value.randomTables.firstOrNull { it.id == tableId } ?: return null
        val entries = RandomTableCodec.parseEntries(tbl.entriesJson, tbl.id)
        return RandomTableCodec.exportCsv(entries)
    }

    fun exportRandomTableJson(tableId: String): String? {
        val tbl = _uiState.value.randomTables.firstOrNull { it.id == tableId } ?: return null
        val entries = RandomTableCodec.parseEntries(tbl.entriesJson, tbl.id)
        return RandomTableCodec.exportJson(
            RandomTableJsonTransfer(
                id = tbl.id,
                title = tbl.title,
                category = tbl.category,
                cultureOrBiome = tbl.cultureOrBiome,
                dieType = tbl.dieType,
                antiRepeatMode = tbl.antiRepeatMode,
                antiRepeatWindow = tbl.antiRepeatWindow,
                entries = entries,
            )
        )
    }

    fun requestAiTableEntries(
        targetTableId: String,
        category: RandomTableCategory,
        cultureOrBiome: String,
        themeHint: String,
        count: Int = 8,
    ) {
        viewModelScope.launch {
            _uiState.update { it.copy(isGeneratingTableWithAi = true, bannerError = null) }
            val result = container.randomTableService.generateEntriesWithAi(
                category = category,
                cultureOrBiome = cultureOrBiome,
                themeHint = themeHint,
                count = count,
                campaignId = _uiState.value.activeCampaign?.id,
            )
            result.onSuccess { entries ->
                _uiState.update {
                    it.copy(
                        isGeneratingTableWithAi = false,
                        aiTableDraftEntries = entries,
                        aiTableDraftTargetId = targetTableId,
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isGeneratingTableWithAi = false,
                        bannerError = err.message ?: "Falha ao gerar entradas com IA.",
                    )
                }
            }
        }
    }

    fun dismissAiTableDraft() {
        _uiState.update { it.copy(aiTableDraftEntries = null, aiTableDraftTargetId = null) }
    }

    fun acceptAiTableDraft(selectedEntries: List<RandomTableEntry>) {
        val targetId = _uiState.value.aiTableDraftTargetId ?: return
        viewModelScope.launch {
            val table = db.worldDao().getRandomTable(targetId)
            if (table != null && !table.isBuiltIn && selectedEntries.isNotEmpty()) {
                val existing = RandomTableCodec.parseEntries(table.entriesJson, table.id)
                val merged = existing + selectedEntries
                container.randomTableService.saveTable(
                    table.copy(entriesJson = RandomTableCodec.encodeEntries(merged))
                )
                _uiState.update {
                    it.copy(
                        aiTableDraftEntries = null,
                        aiTableDraftTargetId = null,
                        statusMessage = "${selectedEntries.size} entradas revisadas adicionadas à tabela.",
                    )
                }
            } else {
                _uiState.update { it.copy(aiTableDraftEntries = null, aiTableDraftTargetId = null) }
            }
        }
    }

    fun injectOracleNote(note: String) {
        _uiState.update { it.copy(injectedOracleNote = note, showOracleSheet = false) }
    }

    fun clearInjectedOracleNote() {
        _uiState.update { it.copy(injectedOracleNote = null) }
    }

    // --- Combat Tracker ---

    fun openCombatSheet() {
        _uiState.update { it.copy(showCombatSheet = true) }
    }

    fun dismissCombatSheet() {
        _uiState.update { it.copy(showCombatSheet = false) }
    }

    fun startQuickCombat(enemyName: String, enemyHp: Int, enemyAc: Int) {
        val campaign = _uiState.value.activeCampaign ?: return
        val sheet = _uiState.value.playerSheet ?: return
        viewModelScope.launch {
            val engine = RulesEngine(_uiState.value.activeRuleset, _uiState.value.enabledModules, container.diceEngine)
            val pcInit = container.diceEngine.roll("1d20").total + engine.attributeModifier(sheet.attributes["DES"] ?: 10)
            val enemyInit = container.diceEngine.roll("1d20").total + 1
            val started = engine.startCombat(
                listOf(
                    CombatantEntry(sheet.id, sheet.name, true, pcInit, sheet.hpCurrent, sheet.hpMax, sheet.baseDefense),
                    CombatantEntry("enemy-${UUID.randomUUID().toString().take(6)}", enemyName, false, enemyInit, enemyHp, enemyHp, enemyAc),
                )
            )
            persistCombatState(campaign.id, started)
        }
    }

    fun advanceCombatTurn() {
        val campaign = _uiState.value.activeCampaign ?: return
        val engine = RulesEngine(_uiState.value.activeRuleset, _uiState.value.enabledModules, container.diceEngine)
        val next = engine.advanceTurn(_uiState.value.combatState)
        viewModelScope.launch { persistCombatState(campaign.id, next) }
    }

    fun adjustCombatantHp(combatantId: String, delta: Int) {
        val campaign = _uiState.value.activeCampaign ?: return
        val current = _uiState.value.combatState
        val updated = current.copy(
            combatants = current.combatants.map { c ->
                if (c.id == combatantId) c.copy(hpCurrent = (c.hpCurrent + delta).coerceIn(0, c.hpMax)) else c
            }
        )
        viewModelScope.launch { persistCombatState(campaign.id, updated) }
    }

    fun endCombat() {
        val campaign = _uiState.value.activeCampaign ?: return
        viewModelScope.launch {
            persistCombatState(
                campaign.id,
                com.example.domain.rules.CombatTrackerState(
                    isActive = false,
                    roundNumber = 1,
                    activeIndex = 0,
                    combatants = emptyList(),
                ),
            )
        }
    }

    private suspend fun persistCombatState(campaignId: String, state: com.example.domain.rules.CombatTrackerState) {
        val existingId = db.characterDao().getCombatState(campaignId)?.id ?: UUID.randomUUID().toString()
        val entity = CombatStateEntity(
            id = existingId,
            campaignId = campaignId,
            isActive = state.isActive,
            roundNumber = state.roundNumber,
            activeCombatantIndex = state.activeIndex,
            combatantsJson = container.deltaApplier.encodeCombatants(state.combatants),
            updatedAtEpochMs = System.currentTimeMillis(),
        )
        db.characterDao().upsertCombatState(entity)
    }

    // --- Intervals, Undo, Rewind, Audit ---

    fun simulateInterval(kind: IntervalKind) {
        val campaign = _uiState.value.activeCampaign ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingTurn = true) }
            container.intervalSimulator.simulate(campaign.id, kind)
                .onSuccess { res ->
                    _uiState.update {
                        it.copy(
                            isProcessingTurn = false,
                            statusMessage = "${kind.labelPtBr}: +${res.healedHp} PV, -${res.relievedStress} Estresse.",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isProcessingTurn = false, bannerError = err.message ?: "Erro no intervalo.")
                    }
                }
        }
    }

    fun undoLastTurn() {
        val latest = _uiState.value.turns.lastOrNull()?.turnIndex ?: return
        if (latest <= 1) {
            _uiState.update { it.copy(statusMessage = "O turno inicial não pode ser desfeito.") }
            return
        }
        rewindToTurn(latest - 1)
    }

    fun rewindToTurn(targetTurnIndex: Int) {
        val campaign = _uiState.value.activeCampaign ?: return
        viewModelScope.launch {
            repo.rewindToTurn(campaign.id, targetTurnIndex)
            _uiState.update { it.copy(statusMessage = "História retrocedida até o turno $targetTurnIndex.") }
        }
    }

    fun regenerateLastTurnKeepingRolls() {
        val campaign = _uiState.value.activeCampaign ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingTurn = true, streamingNarration = "", bannerError = null) }
            val result = container.turnOrchestrator.regenerateLastTurnKeepingRolls(
                campaignId = campaign.id,
                onNarrationStream = { live -> _uiState.update { it.copy(streamingNarration = live) } },
            )
            handleTurnResult(result)
        }
    }

    fun runCoherenceAudit() {
        val campaign = _uiState.value.activeCampaign ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isAuditing = true, bannerError = null) }
            val result = container.coherenceAuditor.runAudit(campaign.id, useAiIfAvailable = true)
            _uiState.update {
                it.copy(
                    isAuditing = false,
                    auditIssues = result.issues,
                    statusMessage = if (result.issues.isEmpty()) {
                        "Auditoria de coerência concluída: nenhuma contradição encontrada."
                    } else {
                        "Auditoria detectou ${result.issues.size} inconsistência(s)."
                    },
                )
            }
        }
    }

    fun dismissAuditIssues() {
        _uiState.update { it.copy(auditIssues = emptyList()) }
    }

    // --- Mochila & Ficha (Módulo 4) ---

    fun updateInventorySearch(query: String) {
        _uiState.update { it.copy(inventorySearchQuery = query) }
        val campaignId = _uiState.value.activeCampaign?.id ?: return
        if (query.isBlank()) {
            _uiState.update { it.copy(inventorySearchMatchedIds = null) }
            return
        }
        viewModelScope.launch {
            val ids = repo.searchInventoryIds(campaignId, query, limit = 50).toSet()
            _uiState.update { it.copy(inventorySearchMatchedIds = ids) }
        }
    }

    fun updatePurse(purse: CurrencyPurse) {
        val campaignId = _uiState.value.activeCampaign?.id ?: return
        viewModelScope.launch {
            repo.updateCurrencyPurse(campaignId, purse)
            _uiState.update { it.copy(statusMessage = "Moedas atualizadas: ${purse.normalized().formatPtBr()}") }
        }
    }

    fun addInventoryItem(name: String, description: String, qty: Int, weight: Double) {
        addDetailedInventoryItem(
            name = name,
            description = description,
            qty = qty,
            weight = weight,
            category = ItemCategory.GERAL,
            container = ItemContainer.BACKPACK,
            equipSlot = EquipSlot.NONE,
            slots = 1.0,
            valueCp = 0,
            notes = "",
            isQuestItem = false,
        )
    }

    fun addDetailedInventoryItem(
        name: String,
        description: String,
        qty: Int,
        weight: Double,
        category: ItemCategory,
        container: ItemContainer,
        equipSlot: EquipSlot,
        slots: Double,
        valueCp: Int,
        notes: String,
        isQuestItem: Boolean,
    ) {
        val campaign = _uiState.value.activeCampaign ?: return
        val pc = _uiState.value.playerCharacter ?: return
        val cleanName = name.trim()
        if (cleanName.isBlank()) return

        viewModelScope.launch {
            db.characterDao().upsertInventoryItem(
                InventoryItemEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = campaign.id,
                    ownerCharacterId = pc.id,
                    name = cleanName,
                    description = description.trim(),
                    quantity = qty.coerceAtLeast(1),
                    unitWeight = weight.coerceAtLeast(0.0),
                    isEquipped = equipSlot != EquipSlot.NONE && container.countsTowardEncumbrance,
                    tagsJson = "[]",
                    updatedAtEpochMs = System.currentTimeMillis(),
                    category = category.name,
                    containerId = container.name,
                    equipSlot = equipSlot.name,
                    slots = slots.coerceAtLeast(0.0),
                    valueCp = valueCp.coerceAtLeast(0),
                    notes = notes.trim(),
                    isQuestItem = isQuestItem,
                )
            )
            _uiState.update { it.copy(statusMessage = "Item '$cleanName' adicionado à mochila.") }
        }
    }

    fun updateInventoryItem(updated: InventoryItemEntity) {
        viewModelScope.launch {
            db.characterDao().upsertInventoryItem(
                updated.copy(updatedAtEpochMs = System.currentTimeMillis())
            )
            _uiState.update { it.copy(statusMessage = "'${updated.name}' atualizado.") }
        }
    }

    fun adjustItemQuantity(item: InventoryItemEntity, delta: Int) {
        viewModelScope.launch {
            val nextQty = item.quantity + delta
            if (nextQty <= 0) {
                db.characterDao().deleteInventoryItem(item.id)
            } else {
                db.characterDao().upsertInventoryItem(
                    item.copy(quantity = nextQty, updatedAtEpochMs = System.currentTimeMillis())
                )
            }
        }
    }

    fun toggleEquipItem(item: InventoryItemEntity) {
        viewModelScope.launch {
            val currentContainer = ItemContainer.fromRaw(item.containerId)
            val nextEquip = !item.isEquipped
            val nextContainer = if (nextEquip && !currentContainer.countsTowardEncumbrance) {
                ItemContainer.BACKPACK.name
            } else {
                item.containerId
            }
            val nextSlot = if (nextEquip && item.equipSlot.isBlank()) {
                when (ItemCategory.fromRaw(item.category)) {
                    ItemCategory.WEAPON -> EquipSlot.MAIN_HAND.name
                    ItemCategory.ARMOR -> EquipSlot.ARMOR.name
                    ItemCategory.SHIELD -> EquipSlot.OFF_HAND.name
                    else -> EquipSlot.ACCESSORY.name
                }
            } else {
                item.equipSlot
            }
            db.characterDao().upsertInventoryItem(
                item.copy(
                    isEquipped = nextEquip,
                    containerId = nextContainer,
                    equipSlot = nextSlot,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
        }
    }

    fun splitInventoryStack(itemId: String, splitAmount: Int) {
        viewModelScope.launch {
            val copy = repo.splitInventoryStack(itemId, splitAmount)
            if (copy != null) {
                _uiState.update { it.copy(statusMessage = "Pilha dividida (${copy.quantity} separada(s)).") }
            }
        }
    }

    fun moveInventoryItemContainer(itemId: String, targetContainer: ItemContainer) {
        viewModelScope.launch {
            repo.moveInventoryItemContainer(itemId, targetContainer)
            _uiState.update { it.copy(statusMessage = "Item movido para ${targetContainer.labelPtBr}.") }
        }
    }

    fun sellInventoryItem(itemId: String, sellQuantity: Int, totalSaleCp: Int) {
        val campaignId = _uiState.value.activeCampaign?.id ?: return
        viewModelScope.launch {
            repo.sellInventoryItem(campaignId, itemId, sellQuantity, totalSaleCp)
            _uiState.update {
                it.copy(
                    statusMessage = "Venda concluída (+${CurrencyPurse.formatValueCp(totalSaleCp)}).",
                )
            }
        }
    }

    fun deleteInventoryItem(itemId: String) {
        viewModelScope.launch {
            db.characterDao().deleteInventoryItem(itemId)
            _uiState.update { it.copy(statusMessage = "Item descartado.") }
        }
    }

    // --- Notes ---

    fun savePlayerNote(title: String, content: String, existingId: String? = null, pinned: Boolean = false) {
        val campaign = _uiState.value.activeCampaign ?: return
        viewModelScope.launch {
            db.worldDao().upsertPlayerNote(
                PlayerNoteEntity(
                    id = existingId ?: UUID.randomUUID().toString(),
                    campaignId = campaign.id,
                    title = title.ifBlank { "Nota" },
                    content = content,
                    isPinned = pinned,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
        }
    }

    fun deletePlayerNote(noteId: String) {
        viewModelScope.launch { db.worldDao().deletePlayerNote(noteId) }
    }

    // --- Character Quick Actions & World Pin ---

    fun rollSkillOrAttribute(title: String, statCode: String?, skillId: String?) {
        val sheet = _uiState.value.playerSheet ?: return
        val engine = RulesEngine(_uiState.value.activeRuleset, _uiState.value.enabledModules, container.diceEngine)
        val outcome = engine.rollCheck(sheet, statCode, skillId, dc = null, requestedAdvantage = AdvantageMode.NORMAL)
        rollCounter += 1L
        _uiState.update {
            it.copy(
                manualRollDisplay = UiManualRollDisplay(
                    title = title,
                    expression = outcome.rollResult.expression,
                    diceValues = outcome.rollResult.outcomes.map { o -> o.value },
                    modifier = outcome.modifierApplied,
                    total = outcome.rollResult.total,
                    dc = null,
                    success = null,
                    isCrit20 = outcome.rollResult.isNatural20,
                    isCrit1 = outcome.rollResult.isNatural1,
                    rollCountToken = rollCounter,
                ),
                showDiceTraySheet = true,
            )
        }
    }

    fun adjustPlayerHp(delta: Int) {
        val pc = _uiState.value.playerCharacter ?: return
        viewModelScope.launch {
            db.characterDao().upsertCharacter(
                pc.copy(
                    hpCurrent = (pc.hpCurrent + delta).coerceIn(0, pc.hpMax),
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
        }
    }

    fun adjustPlayerStress(delta: Int) {
        val pc = _uiState.value.playerCharacter ?: return
        viewModelScope.launch {
            db.characterDao().upsertCharacter(
                pc.copy(
                    stressCurrent = (pc.stressCurrent + delta).coerceIn(0, pc.stressMax),
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
        }
    }

    fun togglePinEntity(entity: GameEntityRecord) {
        viewModelScope.launch {
            db.worldDao().upsertEntity(
                entity.copy(isPinned = !entity.isPinned, updatedAtEpochMs = System.currentTimeMillis())
            )
        }
    }

    // --- Mestre & Session Zero Live Editing (Módulo 3) ---

    fun updateCampaignMasterConfig(
        genreTone: String,
        toneProfile: ToneProfile,
        playStyleProfile: PlayStyleProfile,
        pillars: PillarScores,
        lethalityLevel: String,
        safetyConfig: SafetyConfig,
        askLevel: AskLevel,
        houseRules: String,
        campaignBible: String,
        styleGuide: String,
    ) {
        val campaign = _uiState.value.activeCampaign ?: return
        val playStyleCode = when {
            playStyleProfile.narrativeVsTactical <= -1 -> "NARRATIVE"
            playStyleProfile.narrativeVsTactical >= 1 -> "TACTICAL"
            else -> "BALANCED"
        }
        val cleanHouse = houseRules.trim().take(600)
        viewModelScope.launch {
            db.campaignDao().updateCampaign(
                campaign.copy(
                    genreTone = genreTone,
                    toneProfileJson = CampaignProfileCodecs.toJson(toneProfile),
                    playStyle = playStyleCode,
                    playStyleProfileJson = CampaignProfileCodecs.toJson(playStyleProfile),
                    pillarsJson = CampaignProfileCodecs.toJson(pillars),
                    lethalityLevel = lethalityLevel,
                    safetyConfigJson = CampaignProfileCodecs.toJson(safetyConfig),
                    linesAndVeilsJson = stringListAdapter.toJson(safetyConfig.toLegacyFlatList()),
                    askLevel = askLevel.name,
                    houseRules = cleanHouse,
                    campaignBible = campaignBible,
                    styleGuide = styleGuide,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
            _uiState.update { it.copy(statusMessage = "Configurações do Mestre salvas para os próximos turnos.") }
        }
    }

    // --- Rulesets & Modules (Módulo 5) ---

    fun importRulesetJson(rawJson: String) {
        viewModelScope.launch {
            when (val res = container.rulesetLoader.parseAndValidate(rawJson)) {
                is RulesetLoadResult.Error -> _uiState.update { it.copy(bannerError = res.messagePtBr) }
                is RulesetLoadResult.Success -> {
                    val pack = res.ruleset
                    db.characterDao().upsertRulesetPack(
                        RulesetPackEntity(
                            id = pack.id,
                            name = pack.name,
                            version = pack.version,
                            isBuiltIn = false,
                            jsonContent = container.rulesetLoader.toJson(pack),
                            createdAtEpochMs = System.currentTimeMillis(),
                            schemaVersion = 1,
                            mechanicType = pack.mechanicType,
                        )
                    )
                    _uiState.value.activeCampaign?.let { active ->
                        db.campaignDao().updateCampaign(
                            active.copy(
                                rulesetPackId = pack.id,
                                updatedAtEpochMs = System.currentTimeMillis(),
                            )
                        )
                        repo.recordRuleDecisionEvent(
                            campaignId = active.id,
                            title = "Pacote de regras ativado: ${pack.name}",
                            detail = "Versão ${pack.version} (${pack.mechanicType}) importada e ativada na campanha.",
                            payloadJson = """{"rulesetPackId":"${pack.id}"}""",
                        )
                    }
                    _uiState.update { it.copy(statusMessage = "Pacote '${pack.name}' importado com sucesso!") }
                }
            }
        }
    }

    fun activateRulesetForActiveCampaign(packId: String) {
        val campaign = _uiState.value.activeCampaign ?: return
        viewModelScope.launch {
            db.campaignDao().updateCampaign(
                campaign.copy(rulesetPackId = packId, updatedAtEpochMs = System.currentTimeMillis())
            )
            val packName = _uiState.value.rulesetPacks.firstOrNull { it.id == packId }?.name ?: packId
            repo.recordRuleDecisionEvent(
                campaignId = campaign.id,
                title = "Sistema alterado para $packName",
                detail = "A ficha e os cálculos passaram a usar as definições deste pacote.",
                payloadJson = """{"rulesetPackId":"$packId"}""",
            )
            _uiState.update { it.copy(statusMessage = "Sistema ativado na campanha.") }
        }
    }

    fun toggleRuleModuleForActiveCampaign(flag: RuleModuleFlag) {
        val campaign = _uiState.value.activeCampaign ?: return
        val current = _uiState.value.enabledModules.toMutableSet()
        val willEnable = flag.id !in current
        if (!willEnable) current.remove(flag.id) else current.add(flag.id)
        if (current.isEmpty()) current.add(RuleModuleFlag.CLASSIC_D20.id)

        val sorted = current.toList().sorted()
        val impact = container.rulesExplainer.simulateModuleToggle(flag, willEnable, _uiState.value.activeRuleset)
        viewModelScope.launch {
            db.campaignDao().updateCampaign(
                campaign.copy(
                    enabledRuleModulesJson = stringListAdapter.toJson(sorted),
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            )
            repo.recordRuleDecisionEvent(
                campaignId = campaign.id,
                title = "${flag.labelPtBr}: ${if (willEnable) "ATIVADO" else "DESATIVADO"}",
                detail = impact.impactSummaryPtBr,
                payloadJson = """{"module":"${flag.id}","enabled":$willEnable}""",
            )
            _uiState.update {
                it.copy(
                    statusMessage = "${flag.labelPtBr} ${if (willEnable) "ativado" else "desativado"} (registrado em Mundo → Decisões).",
                )
            }
        }
    }

    // --- Provider Keys & App Preferences ---

    fun saveProviderKey(
        providerType: ProviderType,
        label: String,
        baseUrl: String,
        allowLocalHttp: Boolean,
        apiKey: String,
        modelId: String,
        narrationPriority: Int,
        maintenancePriority: Int,
    ) {
        viewModelScope.launch {
            container.providerKeyRepository.saveKey(
                providerType = providerType,
                label = label,
                baseUrl = baseUrl,
                allowLocalHttp = allowLocalHttp,
                plaintextApiKey = apiKey,
                modelId = modelId,
                narrationPriority = narrationPriority,
                maintenancePriority = maintenancePriority,
            ).onSuccess {
                _uiState.update { it.copy(statusMessage = "Chave '$label' salva com criptografia Keystore.") }
            }.onFailure { err ->
                _uiState.update { it.copy(bannerError = err.message ?: "Erro ao salvar chave.") }
            }
        }
    }

    fun deleteProviderKey(id: String) {
        viewModelScope.launch { container.providerKeyRepository.deleteKey(id) }
    }

    fun toggleProviderKeyEnabled(id: String, enabled: Boolean) {
        viewModelScope.launch { container.providerKeyRepository.setKeyEnabled(id, enabled) }
    }

    fun updateProviderPriorities(id: String, narrationPriority: Int, maintenancePriority: Int) {
        viewModelScope.launch {
            container.providerKeyRepository.updateKeyPriorities(id, narrationPriority, maintenancePriority)
        }
    }

    fun updateProviderModel(id: String, modelId: String) {
        viewModelScope.launch {
            container.providerKeyRepository.updateKeyModel(id, modelId)
            _uiState.update { it.copy(statusMessage = "Modelo atualizado para $modelId.") }
        }
    }

    fun updateCostTier(tier: CostTier) {
        viewModelScope.launch { container.preferencesDataStore.updateCostTier(tier) }
    }

    fun updateAutoRollDice(enabled: Boolean) {
        viewModelScope.launch { container.preferencesDataStore.updateAutoRollDice(enabled) }
    }

    fun updateNarrationWordLimit(limit: Int) {
        viewModelScope.launch { container.preferencesDataStore.updateNarrationWordLimit(limit) }
    }

    fun updateHapticsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.preferencesDataStore.updateHapticsEnabled(enabled) }
    }

    fun updateHighContrast(enabled: Boolean) {
        viewModelScope.launch { container.preferencesDataStore.updateHighContrast(enabled) }
    }

    fun updateAccessibility(fontScale: Float, highContrast: Boolean, hapticsEnabled: Boolean) {
        viewModelScope.launch {
            container.preferencesDataStore.updateAccessibility(fontScale, highContrast, hapticsEnabled)
        }
    }

    // --- Backup & Export ---

    suspend fun exportActiveCampaignJson(): Result<String> {
        val cid = _uiState.value.activeCampaign?.id
            ?: return Result.failure(IllegalStateException("Selecione uma campanha ativa primeiro."))
        return container.campaignBackupManager.exportCampaignJson(cid)
    }

    suspend fun exportActiveCampaignMarkdown(): Result<String> {
        val cid = _uiState.value.activeCampaign?.id
            ?: return Result.failure(IllegalStateException("Selecione uma campanha ativa primeiro."))
        return container.campaignBackupManager.exportCampaignMarkdown(cid)
    }

    fun importCampaignBackupJson(jsonText: String) {
        viewModelScope.launch {
            container.campaignBackupManager.importCampaignJson(jsonText)
                .onSuccess { summary ->
                    container.preferencesDataStore.updateActiveCampaignId(summary.campaignId)
                    _uiState.update {
                        it.copy(
                            selectedTab = GrimorioTab.MESA,
                            maisRoute = MaisRoute.HUB,
                            statusMessage = "Campanha '${summary.title}' importada (${summary.turnsImported} turnos).",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { it.copy(bannerError = err.message ?: "Falha na importação do backup.") }
                }
        }
    }

    fun closeCurrentSessionAndBackup() {
        val cid = _uiState.value.activeCampaign?.id ?: return
        viewModelScope.launch {
            _uiState.update { it.copy(isProcessingTurn = true, bannerError = null) }
            val latestSummary = _uiState.value.summaries.firstOrNull()?.content.orEmpty()
            container.campaignBackupManager.closeSessionAndBackup(cid, latestSummary)
                .onSuccess { summary ->
                    _uiState.update {
                        it.copy(
                            isProcessingTurn = false,
                            statusMessage = "Sessão ${summary.closedSessionNumber} encerrada! Sessão ${summary.nextSessionNumber} aberta e backup ${summary.backupFileName} salvo.",
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(isProcessingTurn = false, bannerError = err.message ?: "Erro ao encerrar sessão.")
                    }
                }
        }
    }

    fun clearBannerError() {
        _uiState.update { it.copy(bannerError = null) }
    }

    fun clearStatusMessage() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return GrimorioViewModel(container) as T
        }
    }
}
