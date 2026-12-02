package com.example.ui

import androidx.annotation.StringRes
import com.example.R
import com.example.data.db.entities.CampaignEntity
import com.example.data.db.entities.CharacterEntity
import com.example.data.db.entities.ClockEntity
import com.example.data.db.entities.EventEntity
import com.example.data.db.entities.FactEntity
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.InventoryItemEntity
import com.example.data.db.entities.LlmCallLogEntity
import com.example.data.db.entities.PlayerNoteEntity
import com.example.data.db.entities.ProviderKeyEntity
import com.example.data.db.entities.RandomTableEntity
import com.example.data.db.entities.RelationEntity
import com.example.data.db.entities.RollLogEntity
import com.example.data.db.entities.RulesetPackEntity
import com.example.data.db.entities.SessionEntity
import com.example.data.db.entities.SummaryEntity
import com.example.data.db.entities.TurnEntity
import com.example.data.prefs.UserPreferences
import com.example.domain.orchestrator.AuditIssueDto
import com.example.domain.orchestrator.PendingRollSession
import com.example.domain.orchestrator.ResolvedRollEntry
import com.example.domain.random.OracleResult
import com.example.domain.random.RandomTableEntry
import com.example.domain.random.ServiceTableDrawResult
import com.example.domain.rules.CharacterSheetState
import com.example.domain.rules.CombatTrackerState
import com.example.domain.rules.CurrencyPurse
import com.example.domain.rules.EncumbranceReport
import com.example.domain.rules.RollMathExplanation
import com.example.domain.rules.RuleModuleFlag
import com.example.domain.rules.RulesGlossaryTopic
import com.example.domain.rules.RulesetLoader
import com.example.domain.rules.RulesetPack

enum class GrimorioTab(@StringRes val labelRes: Int) {
    MESA(R.string.tab_mesa),
    FICHA(R.string.tab_ficha),
    MOCHILA(R.string.tab_mochila),
    MUNDO(R.string.tab_mundo),
    MAIS(R.string.tab_mais),
}

enum class MaisRoute(val titlePtBr: String) {
    HUB("Mais"),
    CAMPANHAS("Campanhas"),
    SISTEMA("Sistema & Regras"),
    TABELAS("Tabelas Aleatórias"),
    MESTRE("Mestre & Tom"),
    GUIA("Guia de Uso"),
    CONFIG("Configurações & Chaves"),
}

data class UiManualRollDisplay(
    val title: String,
    val expression: String,
    val diceValues: List<Int>,
    val modifier: Int,
    val total: Int,
    val dc: Int?,
    val success: Boolean?,
    val isCrit20: Boolean,
    val isCrit1: Boolean,
    val rollCountToken: Long,
)

data class GrimorioUiState(
    val selectedTab: GrimorioTab = GrimorioTab.MESA,
    val maisRoute: MaisRoute = MaisRoute.HUB,
    val campaigns: List<CampaignEntity> = emptyList(),
    val activeCampaign: CampaignEntity? = null,
    val sessions: List<SessionEntity> = emptyList(),
    val turns: List<TurnEntity> = emptyList(),
    val campaignEvents: List<EventEntity> = emptyList(),
    val playerCharacter: CharacterEntity? = null,
    val playerSheet: CharacterSheetState? = null,
    val purse: CurrencyPurse = CurrencyPurse(),
    val encumbrance: EncumbranceReport? = null,
    val inventory: List<InventoryItemEntity> = emptyList(),
    val inventorySearchQuery: String = "",
    val inventorySearchMatchedIds: Set<String>? = null,
    val rollLogs: List<RollLogEntity> = emptyList(),
    val selectedRollExplanation: RollMathExplanation? = null,
    val combatState: CombatTrackerState = CombatTrackerState(
        isActive = false,
        roundNumber = 1,
        activeIndex = 0,
        combatants = emptyList(),
    ),
    val playerKnownFacts: List<FactEntity> = emptyList(),
    val entities: List<GameEntityRecord> = emptyList(),
    val clocks: List<ClockEntity> = emptyList(),
    val relations: List<RelationEntity> = emptyList(),
    val summaries: List<SummaryEntity> = emptyList(),
    val playerNotes: List<PlayerNoteEntity> = emptyList(),
    val randomTables: List<RandomTableEntity> = emptyList(),
    val rulesetPacks: List<RulesetPackEntity> = emptyList(),
    val activeRuleset: RulesetPack = RulesetLoader().loadDefault(),
    val enabledModules: Set<String> = RuleModuleFlag.entries.map { it.id }.toSet(),
    val providerKeys: List<ProviderKeyEntity> = emptyList(),
    val callLogs: List<LlmCallLogEntity> = emptyList(),
    val preferences: UserPreferences = UserPreferences(),
    val suggestions: List<String> = emptyList(),
    val isProcessingTurn: Boolean = false,
    val streamingNarration: String = "",
    val pendingRollSession: PendingRollSession? = null,
    val pendingResolvedRolls: List<ResolvedRollEntry> = emptyList(),
    val manualRollDisplay: UiManualRollDisplay? = null,
    val lastOracleResult: OracleResult? = null,
    val lastTableEntry: String? = null,
    val lastTableDraw: ServiceTableDrawResult? = null,
    val injectedOracleNote: String? = null,
    val lastRuleLookupQuery: String? = null,
    val lastRuleLookupTopics: List<RulesGlossaryTopic> = emptyList(),
    val auditIssues: List<AuditIssueDto> = emptyList(),
    val isAuditing: Boolean = false,
    val isGeneratingTableWithAi: Boolean = false,
    val aiTableDraftEntries: List<RandomTableEntry>? = null,
    val aiTableDraftTargetId: String? = null,
    val showSessionZeroWizard: Boolean = false,
    val showDiceTraySheet: Boolean = false,
    val showOracleSheet: Boolean = false,
    val showCombatSheet: Boolean = false,
    val showQuickBagSheet: Boolean = false,
    val bannerError: String? = null,
    val statusMessage: String? = null,
)
