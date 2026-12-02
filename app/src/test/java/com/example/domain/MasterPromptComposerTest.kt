package com.example.domain

import com.example.domain.prompts.AskLevel
import com.example.domain.prompts.LethalityOption
import com.example.domain.prompts.MasterPromptComposer
import com.example.domain.prompts.PillarScores
import com.example.domain.prompts.SafetyConfig
import com.example.domain.prompts.ToneProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterPromptComposerTest {

    private val composer = MasterPromptComposer()

    @Test
    fun `composer emits ordered layers respects house rules 600 char cap and estimates tokens`() {
        val longHouseRules = "A".repeat(750)
        val composed = composer.compose(
            campaignTitle = "Crônica da Neblina",
            genreTone = "Intriga Urbana & Guildas",
            campaignBible = "Cidade portuária governada por três casas mercantes.",
            styleGuide = "Segunda pessoa, frases curtas.",
            lethalityLevel = LethalityOption.BRUTAL.name,
            playStyle = "TACTICAL",
            activeRuleModulesLabel = "Núcleo d20, Ferimentos",
            narrationWordLimit = 240,
            toneProfile = ToneProfile(
                sombrioHeroico = -2,
                serioLeve = -1,
                realistaEpico = -1,
                violenciaImplicitaExplicita = 1,
                ritmoContemplativoAcelerado = 1,
                moralClaraCinzenta = 2,
            ),
            pillars = PillarScores(combate = 1, exploracao = 2, social = 3, misterio = 3),
            safetyConfig = SafetyConfig(
                lines = listOf("Violência sexual"),
                veils = listOf("Tortura explícita"),
                invites = listOf("Reviravoltas políticas"),
                customNotes = "Foco em investigação.",
            ),
            askLevel = AskLevel.DETALHISTA,
            houseRules = longHouseRules,
        )

        assertEquals(
            listOf(
                "core_protocol",
                "campaign_bible",
                "tone_pillars",
                "conduct_lethality",
                "safety",
                "house_rules",
            ),
            composed.layers.map { it.id },
        )
        assertTrue(composed.totalEstimatedTokens > 0)
        assertTrue(composed.layers.all { it.estimatedTokens > 0 })

        val houseLayer = composed.layers.first { it.id == "house_rules" }
        val houseBody = houseLayer.content.removePrefix("[REGRAS DA CASA]\n")
        assertEquals(600, houseBody.length)

        assertTrue(composed.fullText.contains("LINHAS (bloqueio absoluto"))
        assertTrue(composed.fullText.contains("VÉUS (corte elegante"))
        assertTrue(composed.fullText.contains("CONVITES (temas bem-vindos)"))
        assertTrue(composed.fullText.contains("DETALHISTA"))
        assertTrue(composed.fullText.contains("Combate: baixo, Exploração: médio, Social: alto, Mistério: alto"))
    }

    @Test
    fun `composer falls back to legacy linesAndVeils when safetyConfig is empty`() {
        val composed = composer.compose(
            campaignTitle = "Mesa Clássica",
            genreTone = "Fantasia Sombria",
            campaignBible = "Ruínas antigas.",
            styleGuide = "",
            lethalityLevel = LethalityOption.STANDARD.name,
            playStyle = "BALANCED",
            activeRuleModulesLabel = "Núcleo d20",
            narrationWordLimit = 220,
            safetyConfig = SafetyConfig(lines = emptyList(), veils = emptyList(), invites = emptyList(), customNotes = ""),
            legacyLinesAndVeils = listOf("Aranhas gigantes"),
            askLevel = AskLevel.MINIMO,
            houseRules = "",
        )

        assertTrue(composed.layers.none { it.id == "house_rules" })
        val safetyLayer = composed.layers.firstOrNull { it.id == "safety" }
        assertTrue(safetyLayer != null && safetyLayer.content.contains("Aranhas gigantes"))
        assertTrue(composed.fullText.contains("MÍNIMA"))
    }
}
