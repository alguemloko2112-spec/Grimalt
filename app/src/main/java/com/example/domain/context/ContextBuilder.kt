package com.example.domain.context

import com.example.domain.facts.CanonicalFact
import com.example.domain.facts.FactStatus
import com.example.domain.facts.FactVisibility
import com.example.domain.prompts.AskLevel
import com.example.domain.prompts.MasterPromptComposer
import com.example.domain.prompts.PillarScores
import com.example.domain.prompts.SafetyConfig
import com.example.domain.prompts.ToneProfile
import com.example.domain.rules.CharacterSheetState
import com.example.domain.rules.CombatTrackerState
import com.example.domain.rules.InventoryEntry
import kotlin.math.exp
import kotlin.math.max

data class ProviderCapabilityProfile(
    val maxContextTokens: Int = 128_000,
    val maxOutputTokens: Int = 2_048,
    val supportsSystemRole: Boolean = true,
    val supportsPromptCacheControl: Boolean = false,
)

data class TokenBudgetConfig(
    val maxInputTokens: Int = 6_000,
    val prefixPercent: Double = 0.20,
    val factsPercent: Double = 0.10,
    val sceneAndSheetPercent: Double = 0.13,
    val retrievalPercent: Double = 0.14,
    val summariesPercent: Double = 0.19,
    val recentTurnsPercent: Double = 0.24,
)

data class LorebookCandidate(
    val id: String,
    val kind: String,
    val name: String,
    val summaryCard: String,
    val ftsRelevance: Double,
    val lastSeenTurnIndex: Int,
    val importance: Int,
    val isPinned: Boolean,
    val isAlive: Boolean,
    val aliases: List<String> = emptyList(),
)

data class ContextSummaryEntry(
    val tier: String,
    val fromTurn: Int,
    val toTurn: Int,
    val text: String,
    val openHooks: List<String> = emptyList(),
)

data class ContextTurnEntry(
    val turnIndex: Int,
    val playerAction: String,
    val narration: String,
)

data class ContextClockEntry(
    val id: String,
    val title: String,
    val current: Int,
    val max: Int,
    val visibility: String,
)

data class ContextRelationEntry(
    val npcId: String,
    val npcName: String,
    val attitudeScore: Int,
    val note: String,
)

data class ContextInput(
    val campaignTitle: String,
    val genreTone: String,
    val lethalityLevel: String,
    val playStyle: String,
    val linesAndVeils: List<String>,
    val campaignBible: String,
    val styleGuide: String,
    val activeRuleModulesLabel: String,
    val narrationWordLimit: Int,
    val currentTurnIndex: Int,
    val worldTimeFormatted: String,
    val currentLocationId: String?,
    val currentLocationName: String,
    val sceneParticipantIds: Set<String>,
    val playerAction: String,
    val playerSheet: CharacterSheetState,
    val inventory: List<InventoryEntry>,
    val combatState: CombatTrackerState?,
    val activeClocks: List<ContextClockEntry>,
    val relations: List<ContextRelationEntry>,
    val canonicalFacts: List<CanonicalFact>,
    val loreCandidates: List<LorebookCandidate>,
    val summaries: List<ContextSummaryEntry>,
    val recentTurns: List<ContextTurnEntry>,
    val injectedRandomnessNote: String? = null,
    val providerSwitched: Boolean = false,
    val toneProfile: ToneProfile = ToneProfile(),
    val pillars: PillarScores = PillarScores(),
    val safetyConfig: SafetyConfig = SafetyConfig(),
    val askLevel: AskLevel = AskLevel.MODERADO,
    val houseRules: String = "",
    val relevantInventoryIds: Set<String> = emptySet(),
    val encumbranceSummary: String? = null,
)

data class ContextSectionBreakdown(
    val prefixTokens: Int,
    val factsTokens: Int,
    val sceneSheetTokens: Int,
    val retrievalTokens: Int,
    val summariesTokens: Int,
    val recentTurnsTokens: Int,
    val totalEstimatedTokens: Int,
    val includedFactIds: List<String>,
    val includedEntityIds: List<String>,
)

data class BuiltContextPrompt(
    val stableSystemPrefix: String,
    val dynamicStateAndMemory: String,
    val recentTurnsBlock: String,
    val userActionMessage: String,
    val breakdown: ContextSectionBreakdown,
)

class ContextBuilder(
    private val estimator: TokenEstimator = TokenEstimator(),
    private val promptComposer: MasterPromptComposer = MasterPromptComposer(estimator),
) {
    fun build(
        input: ContextInput,
        budget: TokenBudgetConfig = TokenBudgetConfig(),
        capabilities: ProviderCapabilityProfile = ProviderCapabilityProfile(),
    ): BuiltContextPrompt {
        val effectiveMaxTokens = minOf(
            budget.maxInputTokens,
            (capabilities.maxContextTokens * 0.80).toInt().coerceAtLeast(1000),
        )

        val userActionMessage = buildUserActionBlock(input)
        val userActionTokens = estimator.estimate(userActionMessage)
        val availableBudget = (effectiveMaxTokens - userActionTokens).coerceAtLeast(600)

        val prefixBudget = (availableBudget * budget.prefixPercent).toInt()
        val factsBudget = (availableBudget * budget.factsPercent).toInt()
        val sceneBudget = (availableBudget * budget.sceneAndSheetPercent).toInt()
        val retrievalBudget = (availableBudget * budget.retrievalPercent).toInt()
        val summariesBudget = (availableBudget * budget.summariesPercent).toInt()
        val recentBudget = (availableBudget * budget.recentTurnsPercent).toInt()

        // 1. Stable Prefix via MasterPromptComposer
        val rawPrefix = promptComposer.compose(
            campaignTitle = input.campaignTitle,
            genreTone = input.genreTone,
            campaignBible = input.campaignBible,
            styleGuide = input.styleGuide,
            lethalityLevel = input.lethalityLevel,
            playStyle = input.playStyle,
            activeRuleModulesLabel = input.activeRuleModulesLabel,
            narrationWordLimit = input.narrationWordLimit,
            toneProfile = input.toneProfile,
            pillars = input.pillars,
            safetyConfig = input.safetyConfig,
            legacyLinesAndVeils = input.linesAndVeils,
            askLevel = input.askLevel,
            houseRules = input.houseRules,
        ).fullText
        val stablePrefix = trimToTokenLimit(rawPrefix, prefixBudget)
        val prefixTokens = estimator.estimate(stablePrefix)

        // 2. Canonical Facts (critical facts prioritized, never lost while budget allows; NPC known_by filtered)
        val (factsBlock, includedFactIds) = buildFactsBlock(input, factsBudget)
        val factsTokens = estimator.estimate(factsBlock)

        // 3. Scene State + Character Sheet + Prioritized Inventory + Clocks + Combat + Randomness
        val rawSceneSheet = buildSceneAndSheetBlock(input)
        val sceneSheetBlock = trimToTokenLimit(rawSceneSheet, sceneBudget)
        val sceneSheetTokens = estimator.estimate(sceneSheetBlock)

        // 4. On-Demand Lorebook Retrieval (scored + forced current scene/location/action entities)
        val (retrievalBlock, includedEntityIds) = buildLorebookBlock(input, retrievalBudget)
        val retrievalTokens = estimator.estimate(retrievalBlock)

        // 5. Hierarchical Summaries + Top-5 Open Hooks
        val summariesBlock = buildSummariesBlock(input, summariesBudget)
        val summariesTokens = estimator.estimate(summariesBlock)

        // 6. Recent Turns
        val recentHeaderOverhead = if (input.providerSwitched) 60 else 15
        val recentTurnsBlock = buildRecentTurnsBlock(
            input = input,
            tokenLimit = max(120, recentBudget - recentHeaderOverhead),
        )
        val recentTokens = estimator.estimate(recentTurnsBlock)

        val dynamicStateAndMemory = listOf(
            factsBlock,
            sceneSheetBlock,
            retrievalBlock,
            summariesBlock,
        ).filter { it.isNotBlank() }.joinToString("\n\n")

        var totalEstimated = prefixTokens + factsTokens + sceneSheetTokens + retrievalTokens +
            summariesTokens + recentTokens + userActionTokens

        val finalRecentBlock = if (totalEstimated > effectiveMaxTokens) {
            val excess = totalEstimated - effectiveMaxTokens
            val tightenedLimit = max(80, recentTokens - excess - 16)
            val trimmed = buildRecentTurnsBlock(input, tightenedLimit)
            totalEstimated = prefixTokens + factsTokens + sceneSheetTokens + retrievalTokens +
                summariesTokens + estimator.estimate(trimmed) + userActionTokens
            trimmed
        } else {
            recentTurnsBlock
        }

        return BuiltContextPrompt(
            stableSystemPrefix = stablePrefix,
            dynamicStateAndMemory = dynamicStateAndMemory,
            recentTurnsBlock = finalRecentBlock,
            userActionMessage = userActionMessage,
            breakdown = ContextSectionBreakdown(
                prefixTokens = prefixTokens,
                factsTokens = factsTokens,
                sceneSheetTokens = sceneSheetTokens,
                retrievalTokens = retrievalTokens,
                summariesTokens = summariesTokens,
                recentTurnsTokens = estimator.estimate(finalRecentBlock),
                totalEstimatedTokens = totalEstimated,
                includedFactIds = includedFactIds,
                includedEntityIds = includedEntityIds,
            ),
        )
    }

    private fun buildFactsBlock(
        input: ContextInput,
        tokenLimit: Int,
    ): Pair<String, List<String>> {
        val activeFacts = input.canonicalFacts.filter { it.status == FactStatus.ACTIVE }
        if (activeFacts.isEmpty()) return "" to emptyList()

        val participantKeys = input.sceneParticipantIds.map { it.lowercase() }.toSet()
        val sorted = activeFacts.sortedWith(
            compareByDescending<CanonicalFact> { it.importance }
                .thenByDescending { it.originTurnIndex }
        )

        val sb = StringBuilder("[FATOS CANÔNICOS]\n")
        val includedIds = mutableListOf<String>()
        var usedTokens = estimator.estimate(sb.toString())

        for (fact in sorted) {
            val visTag = if (fact.visibility == FactVisibility.DM_ONLY) "DM_ONLY" else "PLAYER"
            val npcKnowledgeNote = if (participantKeys.isNotEmpty()) {
                val sceneKnowers = fact.knownBy.filter { knower ->
                    val k = knower.lowercase()
                    k == "all" || k in participantKeys
                }
                if (sceneKnowers.isEmpty()) " (NPCs da cena NÃO sabem)" else " (Sabem: ${sceneKnowers.joinToString(",")})"
            } else ""

            val line = "- [${fact.id}|imp:${fact.importance}|$visTag] ${fact.subject} ${fact.predicate}: ${fact.objectValue}$npcKnowledgeNote\n"
            val lineTokens = estimator.estimate(line)
            if (usedTokens + lineTokens > tokenLimit && includedIds.isNotEmpty()) {
                continue
            }
            if (usedTokens + lineTokens <= tokenLimit || includedIds.isEmpty()) {
                sb.append(line)
                usedTokens += lineTokens
                includedIds += fact.id
            }
        }
        return sb.toString().trim() to includedIds
    }

    private fun buildSceneAndSheetBlock(input: ContextInput): String = buildString {
        val s = input.playerSheet
        appendLine("[ESTADO ATUAL]")
        appendLine("Local: ${input.currentLocationName} | Tempo do Mundo: ${input.worldTimeFormatted} | Turno: ${input.currentTurnIndex}")
        val attrs = s.attributes.entries.joinToString(" ") { "${it.key}:${it.value}" }
        appendLine("Ficha ${s.name} (Nv ${s.level}): PV ${s.hpCurrent}/${s.hpMax} | Def ${s.baseDefense} | Estresse ${s.stressCurrent}/${s.stressMax} | Ouro ${s.gold}")
        appendLine("Atributos: $attrs")
        if (s.wounds.isNotEmpty()) {
            appendLine("Ferimentos: ${s.wounds.joinToString(", ") { "${it.label} (${it.severity.labelPtBr})" }}")
        }
        if (s.conditions.isNotEmpty()) {
            appendLine("Condições: ${s.conditions.joinToString(", ")}")
        }
        if (input.inventory.isNotEmpty()) {
            // Prioritize equipped, fast belt items, and FTS-matched inventory IDs
            val prioritized = input.inventory.sortedWith(
                compareByDescending<InventoryEntry> { it.id in input.relevantInventoryIds }
                    .thenByDescending { it.isEquipped }
                    .thenByDescending { it.container.countsTowardEncumbrance }
            ).take(12)
            val itemsSummary = prioritized.joinToString(", ") { item ->
                val tag = buildList {
                    if (item.isEquipped) add("Equipado")
                    if (!item.container.countsTowardEncumbrance) add(item.container.labelPtBr)
                }.joinToString(",")
                val suffix = if (tag.isNotEmpty()) " [$tag]" else ""
                "${item.name} x${item.quantity}$suffix"
            }
            val loadNote = input.encumbranceSummary?.let { " ($it)" }.orEmpty()
            appendLine("Inventário$loadNote: $itemsSummary")
        }
        if (input.activeClocks.isNotEmpty()) {
            val clocks = input.activeClocks.joinToString("; ") { "${it.title} (${it.current}/${it.max})" }
            appendLine("Relógios Ativos: $clocks")
        }
        val activeCombat = input.combatState
        if (activeCombat != null && activeCombat.isActive) {
            val order = activeCombat.combatants.joinToString(" -> ") {
                "${it.name}[Inic:${it.initiative},PV:${it.hpCurrent}/${it.hpMax}]"
            }
            appendLine("Combate (Rodada ${activeCombat.roundNumber}): $order")
        }
        if (!input.injectedRandomnessNote.isNullOrBlank()) {
            appendLine("Oráculo/Tabela do App: ${input.injectedRandomnessNote}")
        }
    }.trim()

    private fun buildLorebookBlock(
        input: ContextInput,
        tokenLimit: Int,
    ): Pair<String, List<String>> {
        if (input.loreCandidates.isEmpty()) return "" to emptyList()
        val actionLower = input.playerAction.lowercase()

        data class ScoredEntity(val candidate: LorebookCandidate, val mandatory: Boolean, val score: Double)

        val scored = input.loreCandidates.map { c ->
            val mentionedInAction = actionLower.contains(c.name.lowercase()) ||
                c.aliases.any { it.isNotBlank() && actionLower.contains(it.lowercase()) }
            val isParticipant = c.id in input.sceneParticipantIds
            val isCurrentLocation = c.id == input.currentLocationId
            val mandatory = mentionedInAction || isParticipant || isCurrentLocation

            val ageTurns = max(0, input.currentTurnIndex - c.lastSeenTurnIndex)
            val recencyDecay = exp(-ageTurns / 25.0) * 5.0
            val pinnedBoost = if (c.isPinned) 4.0 else 0.0
            val mandatoryBoost = if (mandatory) 100.0 else 0.0
            val totalScore = mandatoryBoost + c.ftsRelevance + recencyDecay + c.importance + pinnedBoost
            ScoredEntity(c, mandatory, totalScore)
        }.sortedByDescending { it.score }

        val relationsByNpc = input.relations.associateBy { it.npcId }
        val sb = StringBuilder("[LOREBOOK & PARTICIPANTES]\n")
        val includedIds = mutableListOf<String>()
        var usedTokens = estimator.estimate(sb.toString())

        for (item in scored) {
            val c = item.candidate
            val rel = relationsByNpc[c.id]
            val aliveTag = if (!c.isAlive) " [MORTO]" else ""
            val relTag = if (rel != null) " | Atitude:${rel.attitudeScore}" else ""
            val line = "- ${c.kind} ${c.name} (id:${c.id})$aliveTag$relTag: ${c.summaryCard}\n"
            val lineTokens = estimator.estimate(line)
            if (usedTokens + lineTokens <= tokenLimit || (item.mandatory && includedIds.isEmpty())) {
                sb.append(line)
                usedTokens += lineTokens
                includedIds += c.id
            }
        }
        return if (includedIds.isEmpty()) "" to emptyList() else sb.toString().trim() to includedIds
    }

    private fun buildSummariesBlock(input: ContextInput, tokenLimit: Int): String {
        if (input.summaries.isEmpty()) return ""
        val sb = StringBuilder("[RESUMOS & GANCHOS]\n")
        val hooks = input.summaries.flatMap { it.openHooks }.distinct().take(5)
        if (hooks.isNotEmpty()) {
            sb.appendLine("Ganchos abertos: ${hooks.joinToString(" | ")}")
        }
        var usedTokens = estimator.estimate(sb.toString())
        val ordered = input.summaries.sortedWith(
            compareBy<ContextSummaryEntry> {
                when (it.tier) {
                    "CAMPAIGN" -> 0
                    "SESSION" -> 1
                    else -> 2
                }
            }.thenByDescending { it.toTurn }
        )
        for (summary in ordered) {
            val line = "[${summary.tier} T${summary.fromTurn}-${summary.toTurn}] ${summary.text}\n"
            val lineTokens = estimator.estimate(line)
            if (usedTokens + lineTokens <= tokenLimit) {
                sb.append(line)
                usedTokens += lineTokens
            }
        }
        return sb.toString().trim()
    }

    private fun buildRecentTurnsBlock(input: ContextInput, tokenLimit: Int): String {
        if (input.recentTurns.isEmpty()) return ""
        val orderedDesc = input.recentTurns.sortedByDescending { it.turnIndex }.take(12)
        val selected = mutableListOf<ContextTurnEntry>()
        val header = if (input.providerSwitched) {
            "[TURNOS RECENTES — CONTINUIDADE DE VOZ (mantenha o mesmo tom e estilo)]\n"
        } else {
            "[TURNOS RECENTES]\n"
        }
        var usedTokens = estimator.estimate(header)

        for ((idx, turn) in orderedDesc.withIndex()) {
            val entryText = buildTurnEntryText(turn, forceFullNarration = input.providerSwitched && idx < 2)
            val entryTokens = estimator.estimate(entryText)
            if (usedTokens + entryTokens <= tokenLimit || selected.isEmpty()) {
                selected += turn
                usedTokens += entryTokens
            } else {
                break
            }
        }

        return buildString {
            append(header)
            selected.sortedBy { it.turnIndex }.forEachIndexed { idx, turn ->
                val isBridge = input.providerSwitched && idx >= selected.size - 2
                append(buildTurnEntryText(turn, forceFullNarration = isBridge))
            }
        }.trim()
    }

    private fun buildTurnEntryText(turn: ContextTurnEntry, forceFullNarration: Boolean): String {
        val narrationText = if (forceFullNarration || turn.narration.length <= 700) {
            turn.narration
        } else {
            turn.narration.take(700) + "..."
        }
        return "T${turn.turnIndex} Jogador: ${turn.playerAction}\nT${turn.turnIndex} Mestre: $narrationText\n"
    }

    private fun buildUserActionBlock(input: ContextInput): String {
        return "Ação do jogador (Turno ${input.currentTurnIndex}): ${input.playerAction.trim()}"
    }

    private fun trimToTokenLimit(text: String, maxTokens: Int): String {
        if (estimator.estimate(text) <= maxTokens) return text
        val maxChars = (maxTokens * estimator.charsPerToken).toInt().coerceAtLeast(80)
        return if (text.length <= maxChars) text else text.take(maxChars - 3) + "..."
    }
}
