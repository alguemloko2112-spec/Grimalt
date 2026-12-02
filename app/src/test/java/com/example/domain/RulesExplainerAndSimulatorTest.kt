package com.example.domain

import com.example.data.db.entities.RollLogEntity
import com.example.domain.dice.AdvantageMode
import com.example.domain.rules.ActiveWound
import com.example.domain.rules.CharacterSheetState
import com.example.domain.rules.RuleModuleFlag
import com.example.domain.rules.RulesExplainer
import com.example.domain.rules.RulesetLoader
import com.example.domain.rules.WoundSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesExplainerAndSimulatorTest {

    private val explainer = RulesExplainer()
    private val ruleset = RulesetLoader().loadDefault()

    @Test
    fun `dc scale table covers 5 to 30 in order`() {
        val table = explainer.buildDcScaleTable()
        assertEquals(listOf(5, 10, 15, 20, 25, 30), table.map { it.dc })
        assertTrue(table.all { it.labelPtBr.isNotBlank() && it.examplePtBr.isNotBlank() })
    }

    @Test
    fun `lookupRule filters glossary topics and includes house rules when present`() {
        val allTopics = explainer.lookupRule(
            query = "",
            ruleset = ruleset,
            enabledModules = setOf(RuleModuleFlag.CLASSIC_D20.id, RuleModuleFlag.WOUNDS.id, RuleModuleFlag.STRESS.id),
            houseRules = "Poções gastam ação bônus.",
        )
        assertTrue(allTopics.any { it.id == "house_rules" })
        assertTrue(allTopics.any { it.id == "testes_cd" })

        val woundHits = explainer.lookupRule(
            query = "ferimentos",
            ruleset = ruleset,
            enabledModules = setOf(RuleModuleFlag.WOUNDS.id),
            houseRules = "",
        )
        assertTrue(woundHits.any { it.id == "ferimentos" })
        assertTrue(woundHits.size < allTopics.size)

        val houseHits = explainer.lookupRule(
            query = "casa",
            ruleset = ruleset,
            enabledModules = setOf(RuleModuleFlag.CLASSIC_D20.id),
            houseRules = "Descanso longo só em cidade segura.",
        )
        assertEquals(1, houseHits.count { it.id == "house_rules" })
    }

    @Test
    fun `simulateModuleToggle explains enabling and disabling impact`() {
        val enableWounds = explainer.simulateModuleToggle(RuleModuleFlag.WOUNDS, true, ruleset)
        val disableWounds = explainer.simulateModuleToggle(RuleModuleFlag.WOUNDS, false, ruleset)
        assertTrue(enableWounds.impactSummaryPtBr.contains("Ferimentos"))
        assertTrue(disableWounds.impactSummaryPtBr.contains("Desativa"))
        assertTrue(enableWounds.affectedMechanics.isNotEmpty())

        val enableStress = explainer.simulateModuleToggle(RuleModuleFlag.STRESS, true, ruleset)
        val disableD20 = explainer.simulateModuleToggle(RuleModuleFlag.CLASSIC_D20, false, ruleset)
        assertTrue(enableStress.impactSummaryPtBr.contains("Estresse"))
        assertTrue(disableD20.impactSummaryPtBr.contains("Atenção"))
    }

    @Test
    fun `explainRollLog breaks down critical 20 wounds and conditions`() {
        val sheet = CharacterSheetState(
            id = "pc-1",
            name = "Kael",
            level = 5,
            hpCurrent = 18,
            hpMax = 24,
            baseDefense = 13,
            stressCurrent = 6,
            stressMax = 10,
            attributes = mapOf("FOR" to 14, "DES" to 16),
            proficientSkills = setOf("furtividade"),
            wounds = listOf(ActiveWound("w1", "Corte no ombro", WoundSeverity.LIGHT)),
            conditions = setOf("Abalado"),
            gold = 12,
        )
        val log = RollLogEntity(
            id = "roll-1",
            campaignId = "camp-1",
            turnId = "turn-1",
            turnIndex = 3,
            requestId = "req-1",
            kind = "CHECK",
            expression = "1d20+4",
            individualRollsJson = "[20]",
            modifier = 4,
            total = 24,
            dc = 18,
            success = true,
            advantageMode = AdvantageMode.NORMAL.name,
            reason = "Furtividade na muralha",
            createdAtEpochMs = 1700000000000L,
        )

        val explanation = explainer.explainRollLog(log, sheet, ruleset)
        assertEquals("Furtividade na muralha", explanation.title)
        assertEquals(24, explanation.finalTotal)
        assertEquals("CD 18", explanation.dcText)
        assertTrue(explanation.verdictText?.startsWith("SUCESSO") == true)
        assertNotNull(explanation.naturalHighlight)
        assertTrue(explanation.naturalHighlight!!.contains("20 Natural"))
        assertTrue(explanation.steps.any { it.label.contains("Modificador total") && it.deltaText == "+4" })
        assertTrue(explanation.steps.any { it.label.contains("ferimentos ativos") && it.deltaText == "-1" })
        assertTrue(explanation.steps.any { it.label.contains("Condições") && it.formula.contains("Abalado") })
    }
}
