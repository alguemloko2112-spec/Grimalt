package com.example.domain.orchestrator

import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.EventEntity
import com.example.data.db.entities.TurnEntity
import com.example.data.repository.CampaignRepository
import com.example.data.repository.CommittedTurnBundle
import com.example.domain.dice.DiceEngine
import com.example.domain.llm.LlmRequestPayload
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.RouterOutcome
import com.example.domain.llm.TaskRole
import com.example.domain.random.RandomTableCategory
import com.example.domain.random.RandomTableService
import com.example.domain.random.RandomTablesAndOracle
import com.example.domain.rules.RuleModuleFlag
import com.example.domain.rules.RulesEngine
import com.example.domain.rules.RulesetLoader
import java.util.UUID

enum class IntervalKind(val labelPtBr: String) {
    SHORT_REST("Descanso Curto (1h)"),
    LONG_REST("Descanso Longo (8h)"),
    TRAVEL("Viagem (4h)"),
}

data class IntervalSimulationResult(
    val narrative: String,
    val healedHp: Int,
    val relievedStress: Int,
    val timeAdvanceMinutes: Int,
    val worldCue: String,
    val clocksAdvanced: List<String>,
)

class IntervalSimulator(
    private val db: GrimorioDatabase,
    private val campaignRepository: CampaignRepository,
    private val providerRouter: ProviderRouter,
    private val rulesetLoader: RulesetLoader,
    private val diceEngine: DiceEngine,
    private val randomTables: RandomTablesAndOracle,
    private val deltaApplier: DeltaApplier,
    private val randomTableService: RandomTableService? = null,
) {
    suspend fun simulate(campaignId: String, kind: IntervalKind): Result<IntervalSimulationResult> {
        val campaign = db.campaignDao().getCampaign(campaignId)
            ?: return Result.failure(IllegalStateException("Campanha não encontrada."))
        val playerChar = db.characterDao().getPlayerCharacter(campaignId)
            ?: return Result.failure(IllegalStateException("Ficha não encontrada."))
        val session = db.campaignDao().getActiveSession(campaignId)
            ?: campaignRepository.createInitialSession(campaignId, 1, "Sessão 1")

        val ruleset = rulesetLoader.loadDefault()
        val enabled = campaignRepository.parseJsonStringList(campaign.enabledRuleModulesJson)
            .ifEmpty { RuleModuleFlag.entries.map { it.id } }
            .toSet()
        val rulesEngine = RulesEngine(ruleset, enabled, diceEngine)
        val sheet = deltaApplier.toSheetState(playerChar)

        var healedHp = 0
        var relievedStress = 0
        val advanceMinutes: Int
        var nextHp = playerChar.hpCurrent
        var nextStress = playerChar.stressCurrent

        when (kind) {
            IntervalKind.SHORT_REST -> {
                val rest = rulesEngine.applyRest(sheet, longRest = false)
                healedHp = rest.healedHp
                relievedStress = rest.relievedStress
                advanceMinutes = rest.timeAdvanceMinutes
                nextHp = rest.newHp
                nextStress = rest.newStress
            }
            IntervalKind.LONG_REST -> {
                val rest = rulesEngine.applyRest(sheet, longRest = true)
                healedHp = rest.healedHp
                relievedStress = rest.relievedStress
                advanceMinutes = rest.timeAdvanceMinutes
                nextHp = rest.newHp
                nextStress = rest.newStress
            }
            IntervalKind.TRAVEL -> {
                advanceMinutes = 240
            }
        }

        val locationHint = campaign.currentLocationName
        val weather = if (randomTableService != null) {
            randomTableService.drawForContext(
                category = RandomTableCategory.WEATHER,
                locationOrBiomeHint = locationHint,
                campaignId = campaignId,
            ).entry
        } else {
            randomTables.drawAvoidingRepeats(
                RandomTableCategory.WEATHER,
                locationHint,
                RandomTablesAndOracle.builtInWeather,
                emptyList(),
            ).entry
        }

        val cueCategory = if (kind == IntervalKind.TRAVEL) {
            RandomTableCategory.ENCOUNTER
        } else {
            RandomTableCategory.RUMOR
        }
        val worldCue = if (randomTableService != null) {
            randomTableService.drawForContext(
                category = cueCategory,
                locationOrBiomeHint = locationHint,
                campaignId = campaignId,
            ).entry
        } else {
            val fallbackList = if (kind == IntervalKind.TRAVEL) {
                RandomTablesAndOracle.builtInEncounters
            } else {
                RandomTablesAndOracle.builtInRumors
            }
            randomTables.drawAvoidingRepeats(cueCategory, locationHint, fallbackList, emptyList()).entry
        }

        val clocks = db.worldDao().getActiveClocks(campaignId)
        val advancedClockNames = mutableListOf<String>()
        val updatedClocks = if (kind != IntervalKind.SHORT_REST && clocks.isNotEmpty()) {
            clocks.take(2).map { clk ->
                val seg = (clk.currentSegments + 1).coerceAtMost(clk.maxSegments)
                advancedClockNames += "${clk.title} ($seg/${clk.maxSegments})"
                clk.copy(
                    currentSegments = seg,
                    status = if (seg >= clk.maxSegments) "TRIGGERED" else clk.status,
                    updatedAtEpochMs = System.currentTimeMillis(),
                )
            }
        } else emptyList()

        val prompt = """
            Simule o intervalo '${kind.labelPtBr}' em '${campaign.title}' (local: ${campaign.currentLocationName}).
            Clima sorteado: $weather.
            Evento/Rumor sorteado: $worldCue.
            Relógios que avançaram: ${if (advancedClockNames.isEmpty()) "nenhum" else advancedClockNames.joinToString(", ")}.
            Narre em 1 parágrafo curto (segunda pessoa, presente) o que mudou no mundo durante esse tempo e encerre perguntando "O que você faz?".
        """.trimIndent()

        val llmRes = providerRouter.execute(campaignId, session.id, null, TaskRole.INTERVAL_SIM) { _, _ ->
            LlmRequestPayload(
                taskRole = TaskRole.INTERVAL_SIM,
                systemPromptPrefix = "Você é o Mestre Autônomo de RPG solo em pt-BR. Narração concisa e atmosférica.",
                dynamicMemoryContext = campaign.campaignBible,
                historyMessages = emptyList(),
                userPrompt = prompt,
                maxOutputTokens = 320,
                temperature = 0.75,
            )
        }

        val narrative = if (llmRes is RouterOutcome.Success) {
            llmRes.response.text.trim()
        } else {
            "Durante o ${kind.labelPtBr.lowercase()}, o céu traz: $weather. Enquanto o tempo passa, chega até você um sinal inquietante: $worldCue. O que você faz?"
        }

        val now = System.currentTimeMillis()
        val nextTurn = db.campaignDao().getLatestActiveTurnIndex(campaignId) + 1
        val turnId = UUID.randomUUID().toString()
        val bundle = CommittedTurnBundle(
            campaignUpdated = campaign.copy(
                worldTimeMinutes = campaign.worldTimeMinutes + advanceMinutes,
                updatedAtEpochMs = now,
            ),
            turn = TurnEntity(
                id = turnId,
                campaignId = campaignId,
                sessionId = session.id,
                turnIndex = nextTurn,
                playerAction = "[Intervalo: ${kind.labelPtBr}]",
                narration = narrative,
                structuredJson = "{}",
                suggestionsJson = "[]",
                providerId = (llmRes as? RouterOutcome.Success)?.response?.providerId ?: "LOCAL_SIM",
                modelId = (llmRes as? RouterOutcome.Success)?.response?.modelId ?: "deterministic",
                inputTokens = (llmRes as? RouterOutcome.Success)?.response?.promptTokens ?: 0,
                outputTokens = (llmRes as? RouterOutcome.Success)?.response?.completionTokens ?: 0,
                cachedTokens = 0,
                latencyMs = (llmRes as? RouterOutcome.Success)?.response?.latencyMs ?: 1L,
                isRewound = false,
                createdAtEpochMs = now,
            ),
            events = listOf(
                EventEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = campaignId,
                    sessionId = session.id,
                    turnId = turnId,
                    turnIndex = nextTurn,
                    eventType = "INTERVAL_SIMULATION",
                    payloadJson = """{"kind":"${kind.name}","healed":$healedHp,"stressRelieved":$relievedStress,"minutes":$advanceMinutes}""",
                    searchableText = "${kind.labelPtBr}: $weather. $worldCue",
                    importance = 5,
                    createdAtEpochMs = now,
                )
            ),
            updatedPlayerCharacter = playerChar.copy(
                hpCurrent = nextHp,
                stressCurrent = nextStress,
                updatedAtEpochMs = now,
            ),
            upsertedClocks = updatedClocks,
        )

        campaignRepository.commitTurnAtomically(bundle)

        return Result.success(
            IntervalSimulationResult(
                narrative = narrative,
                healedHp = healedHp,
                relievedStress = relievedStress,
                timeAdvanceMinutes = advanceMinutes,
                worldCue = worldCue,
                clocksAdvanced = advancedClockNames,
            )
        )
    }
}
