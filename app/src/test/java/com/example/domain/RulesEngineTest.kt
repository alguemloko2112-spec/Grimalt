package com.example.domain

import com.example.domain.dice.DiceEngine
import com.example.domain.rules.CharacterSheetState
import com.example.domain.rules.CombatantEntry
import com.example.domain.rules.InventoryEntry
import com.example.domain.rules.RuleModuleFlag
import com.example.domain.rules.RulesEngine
import com.example.domain.rules.RulesetLoadResult
import com.example.domain.rules.RulesetLoader
import com.example.domain.rules.WoundSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RulesEngineTest {

    private val loader = RulesetLoader()
    private val defaultRuleset = loader.loadDefault()

    private fun sampleSheet(hpCurrent: Int = 20, hpMax: Int = 20): CharacterSheetState = CharacterSheetState(
        id = "pc-1",
        name = "Aldric",
        level = 1,
        hpCurrent = hpCurrent,
        hpMax = hpMax,
        baseDefense = 12,
        stressCurrent = 3,
        stressMax = 10,
        attributes = mapOf("FOR" to 14, "DES" to 16, "CON" to 12, "INT" to 10, "SAB" to 12, "CAR" to 8),
        proficientSkills = setOf("furtividade", "percepcao"),
        wounds = emptyList(),
        conditions = emptySet(),
        gold = 50,
    )

    @Test
    fun `custom ruleset import validates attributes and skills`() {
        val invalidJson = """
            {
              "id": "custom_1",
              "name": "Custom",
              "version": "1.0",
              "description": "Teste",
              "attributes": [{ "code": "FOR", "name": "Força" }],
              "skills": [{ "id": "magia", "name": "Magia", "attribute": "INT" }],
              "defenseAttribute": "FOR"
            }
        """.trimIndent()
        val result = loader.parseAndValidate(invalidJson)
        assertTrue(result is RulesetLoadResult.Error)

        val validExported = loader.toJson(defaultRuleset)
        assertTrue(loader.parseAndValidate(validExported) is RulesetLoadResult.Success)
    }

    @Test
    fun `wounds and stress modules respect campaign toggle flags`() {
        val grimdarkEngine = RulesEngine(
            ruleset = defaultRuleset,
            enabledModules = setOf(RuleModuleFlag.CLASSIC_D20.id, RuleModuleFlag.WOUNDS.id, RuleModuleFlag.STRESS.id),
            diceEngine = DiceEngine { 10 },
        )
        val classicOnlyEngine = RulesEngine(
            ruleset = defaultRuleset,
            enabledModules = setOf(RuleModuleFlag.CLASSIC_D20.id),
            diceEngine = DiceEngine { 10 },
        )

        val sheet = sampleSheet(hpCurrent = 20, hpMax = 20)
        val woundOutcome = grimdarkEngine.applyHpDelta(sheet, -10) { "w-1" }
        assertNotNull(woundOutcome.newWound)
        assertEquals(WoundSeverity.HEAVY, woundOutcome.newWound?.severity)

        val noWoundOutcome = classicOnlyEngine.applyHpDelta(sheet, -10) { "w-2" }
        assertNull(noWoundOutcome.newWound)

        val stressOn = grimdarkEngine.applyStressDelta(sheet, 4)
        assertEquals(7, stressOn.newStress)
        assertTrue(stressOn.becameShaken)

        val stressOff = classicOnlyEngine.applyStressDelta(sheet, 4)
        assertEquals(3, stressOff.newStress)
        assertFalse(stressOff.becameShaken)
    }

    @Test
    fun `encumbrance and combat initiative order are computed deterministically`() {
        val engine = RulesEngine(defaultRuleset)
        val sheet = sampleSheet()
        val encumbrance = engine.computeEncumbrance(
            sheet,
            listOf(
                InventoryEntry("i1", "Cota de Malha", 1, 20.0),
                InventoryEntry("i2", "Tocha", 4, 0.5),
            ),
        )
        assertEquals(70.0, encumbrance.maxWeight, 0.01)
        assertFalse(encumbrance.isOverburdened)

        val combat = engine.startCombat(
            listOf(
                CombatantEntry("e1", "Goblin", false, initiative = 14, hpCurrent = 7, hpMax = 7, defenseAc = 13),
                CombatantEntry("pc", "Aldric", true, initiative = 18, hpCurrent = 20, hpMax = 20, defenseAc = 14),
                CombatantEntry("e2", "Orc", false, initiative = 9, hpCurrent = 0, hpMax = 15, defenseAc = 13),
            )
        )
        assertEquals("Aldric", combat.combatants[0].name)
        val next = engine.advanceTurn(combat)
        assertEquals("Goblin", next.combatants[next.activeIndex].name)
        val wrap = engine.advanceTurn(next)
        assertEquals(2, wrap.roundNumber)
        assertEquals("Aldric", wrap.combatants[wrap.activeIndex].name)
    }
}
