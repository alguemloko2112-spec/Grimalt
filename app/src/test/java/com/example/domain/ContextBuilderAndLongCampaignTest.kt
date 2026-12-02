package com.example.domain

import com.example.domain.context.ContextBuilder
import com.example.domain.context.ContextClockEntry
import com.example.domain.context.ContextInput
import com.example.domain.context.ContextRelationEntry
import com.example.domain.context.ContextSummaryEntry
import com.example.domain.context.ContextTurnEntry
import com.example.domain.context.LorebookCandidate
import com.example.domain.context.ProviderCapabilityProfile
import com.example.domain.context.TokenBudgetConfig
import com.example.domain.facts.CanonicalFact
import com.example.domain.facts.FactVisibility
import com.example.domain.rules.CharacterSheetState
import com.example.domain.rules.InventoryEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextBuilderAndLongCampaignTest {

    private fun baseSheet() = CharacterSheetState(
        id = "pc-1",
        name = "Kael",
        level = 5,
        hpCurrent = 34,
        hpMax = 40,
        baseDefense = 15,
        stressCurrent = 2,
        stressMax = 10,
        attributes = mapOf("FOR" to 14, "DES" to 16, "CON" to 14, "INT" to 12, "SAB" to 12, "CAR" to 10),
        proficientSkills = setOf("percepcao", "furtividade"),
        wounds = emptyList(),
        conditions = emptySet(),
        gold = 120,
    )

    @Test
    fun `context builder is deterministic and bridges narration on provider switch`() {
        val builder = ContextBuilder()
        val input = ContextInput(
            campaignTitle = "Coroa de Cinzas",
            genreTone = "Fantasia Sombria",
            lethalityLevel = "STANDARD",
            playStyle = "BALANCED",
            linesAndVeils = listOf("Sem violência gráfica extrema"),
            campaignBible = "O reino de Vaelor ruiu após o Eclipse Escarlate.",
            styleGuide = "Frases curtas, tom melancólico.",
            activeRuleModulesLabel = "d20 Clássico + Ferimentos + Estresse",
            narrationWordLimit = 180,
            currentTurnIndex = 12,
            worldTimeFormatted = "Dia 3, 21:30",
            currentLocationId = "loc-cripta",
            currentLocationName = "Cripta Submersa",
            sceneParticipantIds = setOf("npc-lyra"),
            playerAction = "Pergunto a Lyra sobre o selo quebrado",
            playerSheet = baseSheet(),
            inventory = listOf(InventoryEntry("i1", "Lanterna", 1, 1.0)),
            combatState = null,
            activeClocks = listOf(ContextClockEntry("c1", "Ritual do Culto", 3, 6, "PLAYER_KNOWN")),
            relations = listOf(ContextRelationEntry("npc-lyra", "Lyra", 2, "Desconfiada mas aliada")),
            canonicalFacts = listOf(
                CanonicalFact("f1", "Selo", "estado", "Quebrado", 10, FactVisibility.PLAYER_KNOWN, setOf("PLAYER", "npc-lyra"), originTurnIndex = 1),
            ),
            loreCandidates = listOf(
                LorebookCandidate("npc-lyra", "NPC", "Lyra", "Erudita exilada", 4.0, 11, 8, true, true),
            ),
            summaries = listOf(ContextSummaryEntry("SCENE", 1, 10, "Kael e Lyra desceram até a cripta.", listOf("Encontrar o fragmento do selo"))),
            recentTurns = listOf(
                ContextTurnEntry(10, "Abro a porta de ferro", "A dobradiça geme e revela degraus úmidos."),
                ContextTurnEntry(11, "Acendo a lanterna", "O feixe dourado recorta inscrições antigas na pedra."),
            ),
            providerSwitched = true,
        )

        val a = builder.build(input)
        val b = builder.build(input)
        assertEquals(a, b)
        assertTrue(a.recentTurnsBlock.contains("CONTINUIDADE DE VOZ"))
        assertTrue(a.breakdown.totalEstimatedTokens <= 6000)
        assertTrue("f1" in a.breakdown.includedFactIds)
        assertTrue("npc-lyra" in a.breakdown.includedEntityIds)
    }

    @Test
    fun `simulated 300 turn campaign never exceeds token budget and preserves critical facts`() {
        val builder = ContextBuilder()
        val budget = TokenBudgetConfig(maxInputTokens = 6_000)
        val capabilities = ProviderCapabilityProfile(maxContextTokens = 128_000)

        val criticalFactIds = listOf("crit-1", "crit-2", "crit-3")
        val allFacts = mutableListOf(
            CanonicalFact("crit-1", "Rei Aldemar", "estado", "Morto por traição na noite do eclipse", 10, FactVisibility.PLAYER_KNOWN, setOf("ALL"), originTurnIndex = 1),
            CanonicalFact("crit-2", "Lâmina de Obsidiana", "dono", "Kael", 10, FactVisibility.PLAYER_KNOWN, setOf("PLAYER"), originTurnIndex = 5),
            CanonicalFact("crit-3", "Chave da Cidadela", "segredo", "Oculta sob o altar da capela norte", 10, FactVisibility.DM_ONLY, setOf("npc-abade"), originTurnIndex = 10),
        )
        val allEntities = mutableListOf(
            LorebookCandidate("npc-abade", "NPC", "Abade Malcor", "Guardião cego da capela", 1.0, 10, 9, true, true),
            LorebookCandidate("loc-capela", "LOCATION", "Capela do Norte", "Ruína tomada por heras", 1.0, 290, 8, false, true),
        )
        val allSummaries = mutableListOf<ContextSummaryEntry>()
        val allTurns = mutableListOf<ContextTurnEntry>()

        for (turn in 1..300) {
            allTurns += ContextTurnEntry(
                turnIndex = turn,
                playerAction = "Investigo o corredor $turn em busca de pistas sobre o culto.",
                narration = "Você avança pelo corredor $turn enquanto gotas ecoam nas lajes frias e sombras dançam nas paredes antigas.",
            )
            if (turn % 5 == 0) {
                allFacts += CanonicalFact(
                    id = "minor-$turn",
                    subject = "Pista $turn",
                    predicate = "detalhe",
                    objectValue = "Marca de bota enlameada no setor $turn",
                    importance = (turn % 5) + 1,
                    visibility = FactVisibility.PLAYER_KNOWN,
                    knownBy = setOf("PLAYER"),
                    originTurnIndex = turn,
                )
            }
            if (turn % 10 == 0) {
                allEntities += LorebookCandidate(
                    id = "npc-$turn",
                    kind = "NPC",
                    name = "Viajante $turn",
                    summaryCard = "Comerciante de passagem pelo distrito $turn com relatos de ataques noturnos.",
                    ftsRelevance = (turn % 4).toDouble(),
                    lastSeenTurnIndex = turn,
                    importance = 4,
                    isPinned = false,
                    isAlive = true,
                )
                allSummaries += ContextSummaryEntry(
                    tier = "SCENE",
                    fromTurn = turn - 9,
                    toTurn = turn,
                    text = "Resumo da cena T${turn - 9}-T$turn: Kael explorou pistas do setor $turn e evitou emboscadas.",
                    openHooks = listOf("Decifrar o símbolo do setor $turn"),
                )
            }

            val prompt = builder.build(
                input = ContextInput(
                    campaignTitle = "Crônica Longa",
                    genreTone = "Fantasia Sombria",
                    lethalityLevel = "LETHAL",
                    playStyle = "BALANCED",
                    linesAndVeils = listOf("Sem tortura explícita"),
                    campaignBible = "Kael busca restaurar a Ordem da Aurora antes que o inverno eterno congele o vale.",
                    styleGuide = "Segunda pessoa, ritmo tenso.",
                    activeRuleModulesLabel = "d20 Clássico + Ferimentos + Estresse",
                    narrationWordLimit = 180,
                    currentTurnIndex = turn,
                    worldTimeFormatted = "Dia ${1 + turn / 24}, ${(turn % 24).toString().padStart(2, '0')}:00",
                    currentLocationId = "loc-capela",
                    currentLocationName = "Capela do Norte",
                    sceneParticipantIds = setOf("npc-abade"),
                    playerAction = "Questiono o Abade Malcor sobre a Capela do Norte",
                    playerSheet = baseSheet(),
                    inventory = listOf(InventoryEntry("i1", "Lâmina de Obsidiana", 1, 2.0)),
                    combatState = null,
                    activeClocks = listOf(ContextClockEntry("clk-1", "Inverno Eterno", (turn / 50).coerceAtMost(6), 6, "PLAYER_KNOWN")),
                    relations = listOf(ContextRelationEntry("npc-abade", "Abade Malcor", 1, "Cooperativo com cautela")),
                    canonicalFacts = allFacts,
                    loreCandidates = allEntities,
                    summaries = allSummaries,
                    recentTurns = allTurns.takeLast(12),
                ),
                budget = budget,
                capabilities = capabilities,
            )

            assertTrue(
                "Turn $turn exceeded 6000 token budget: ${prompt.breakdown.totalEstimatedTokens}",
                prompt.breakdown.totalEstimatedTokens <= 6_000,
            )
            if (turn == 300) {
                for (critId in criticalFactIds) {
                    assertTrue(
                        "Critical fact $critId missing at turn 300!",
                        critId in prompt.breakdown.includedFactIds,
                    )
                }
                assertTrue("npc-abade" in prompt.breakdown.includedEntityIds)
                assertTrue("loc-capela" in prompt.breakdown.includedEntityIds)
            }
        }
    }
}
