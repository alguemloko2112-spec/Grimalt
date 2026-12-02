package com.example.domain.rules

import com.example.domain.dice.AdvantageMode
import com.example.domain.dice.DiceEngine
import com.example.domain.dice.DiceRollResult
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

enum class WoundSeverity(val labelPtBr: String) {
    LIGHT("Ferimento Leve"),
    HEAVY("Ferimento Grave"),
}

data class ActiveWound(
    val id: String,
    val label: String,
    val severity: WoundSeverity,
)

data class CharacterSheetState(
    val id: String,
    val name: String,
    val level: Int,
    val hpCurrent: Int,
    val hpMax: Int,
    val baseDefense: Int,
    val stressCurrent: Int,
    val stressMax: Int,
    val attributes: Map<String, Int>,
    val proficientSkills: Set<String>,
    val wounds: List<ActiveWound>,
    val conditions: Set<String>,
    val gold: Int,
)

data class InventoryEntry(
    val id: String,
    val name: String,
    val quantity: Int,
    val unitWeight: Double,
    val container: ItemContainer = ItemContainer.BACKPACK,
    val slots: Double = 1.0,
    val isEquipped: Boolean = false,
    val category: ItemCategory = ItemCategory.GERAL,
    val equipSlot: EquipSlot = EquipSlot.NONE,
    val valueCp: Int = 0,
)

data class EncumbranceReport(
    val totalWeight: Double,
    val maxWeight: Double,
    val isOverburdened: Boolean,
    val carriedSlots: Double = 0.0,
    val maxSlots: Int = 10,
    val storedWeight: Double = 0.0,
    val isSlotOverburdened: Boolean = false,
)

data class CheckOutcome(
    val rollResult: DiceRollResult,
    val modifierApplied: Int,
    val dc: Int?,
    val success: Boolean?,
    val margin: Int?,
)

data class HpUpdateOutcome(
    val newHp: Int,
    val newWound: ActiveWound?,
    val addedConditions: Set<String>,
    val collapsedByWounds: Boolean,
)

data class StressUpdateOutcome(
    val newStress: Int,
    val becameShaken: Boolean,
    val sufferedBreak: Boolean,
    val addedConditions: Set<String>,
)

data class RestOutcome(
    val newHp: Int,
    val healedHp: Int,
    val newStress: Int,
    val relievedStress: Int,
    val clearedConditions: Set<String>,
    val timeAdvanceMinutes: Int,
    val restRoll: DiceRollResult?,
)

data class CombatantEntry(
    val id: String,
    val name: String,
    val isPlayerOrAlly: Boolean,
    val initiative: Int,
    val hpCurrent: Int,
    val hpMax: Int,
    val defenseAc: Int,
    val conditions: Set<String> = emptySet(),
)

data class CombatTrackerState(
    val isActive: Boolean,
    val roundNumber: Int,
    val activeIndex: Int,
    val combatants: List<CombatantEntry>,
)

class RulesEngine(
    private val ruleset: RulesetPack,
    private val enabledModules: Set<String> = setOf(
        RuleModuleFlag.CLASSIC_D20.id,
        RuleModuleFlag.WOUNDS.id,
        RuleModuleFlag.STRESS.id,
    ),
    private val diceEngine: DiceEngine = DiceEngine(),
) {
    val isWoundsEnabled: Boolean get() = RuleModuleFlag.WOUNDS.id in enabledModules
    val isStressEnabled: Boolean get() = RuleModuleFlag.STRESS.id in enabledModules

    fun attributeModifier(score: Int): Int = floor((score - 10) / 2.0).toInt()

    fun proficiencyBonus(level: Int): Int = 2 + ((max(1, level) - 1) / 4)

    fun computeDefense(sheet: CharacterSheetState): Int {
        val attrCode = ruleset.defenseAttribute.uppercase()
        val attrMod = attributeModifier(sheet.attributes[attrCode] ?: 10)
        return max(sheet.baseDefense, ruleset.baseDefense + attrMod)
    }

    fun computeEncumbrance(
        sheet: CharacterSheetState,
        items: List<InventoryEntry>,
    ): EncumbranceReport {
        val strScore = sheet.attributes["FOR"] ?: 10
        val maxWeight = max(5.0, strScore * ruleset.carryCapacityPerStr)
        val maxSlots = max(6, strScore)

        val carried = items.filter { it.container.countsTowardEncumbrance }
        val stored = items.filterNot { it.container.countsTowardEncumbrance }

        val totalWeight = carried.sumOf { max(0, it.quantity) * max(0.0, it.unitWeight) }
        val storedWeight = stored.sumOf { max(0, it.quantity) * max(0.0, it.unitWeight) }
        val carriedSlots = carried.sumOf { max(0, it.quantity) * max(0.0, it.slots) }

        val weightOver = totalWeight > maxWeight
        val slotOver = carriedSlots > maxSlots.toDouble()
        return EncumbranceReport(
            totalWeight = totalWeight,
            maxWeight = maxWeight,
            isOverburdened = weightOver || slotOver,
            carriedSlots = carriedSlots,
            maxSlots = maxSlots,
            storedWeight = storedWeight,
            isSlotOverburdened = slotOver,
        )
    }

    fun computeCheckModifier(
        sheet: CharacterSheetState,
        statCode: String?,
        skillId: String?,
    ): Pair<Int, Boolean> {
        val normalizedSkill = skillId?.trim()?.lowercase()
        val skillDef = ruleset.skills.firstOrNull {
            it.id.equals(normalizedSkill, ignoreCase = true) ||
                it.name.equals(normalizedSkill, ignoreCase = true)
        }
        val effectiveAttr = (statCode?.takeIf { it.isNotBlank() } ?: skillDef?.attribute ?: "FOR").uppercase()
        var mod = attributeModifier(sheet.attributes[effectiveAttr] ?: 10)

        if (skillDef != null && sheet.proficientSkills.any { it.equals(skillDef.id, ignoreCase = true) }) {
            mod += proficiencyBonus(sheet.level)
        }

        if (isWoundsEnabled) {
            for (wound in sheet.wounds) {
                mod += when (wound.severity) {
                    WoundSeverity.LIGHT -> ruleset.woundModule.lightWoundPenalty
                    WoundSeverity.HEAVY -> ruleset.woundModule.heavyWoundPenalty
                }
            }
        }

        var forcedDisadvantage = false
        for (condId in sheet.conditions) {
            val def = ruleset.conditions.firstOrNull { it.id.equals(condId, ignoreCase = true) }
            if (def != null) {
                mod += def.checkPenalty
                if (def.disadvantageOnChecks) forcedDisadvantage = true
            }
        }
        return mod to forcedDisadvantage
    }

    fun rollCheck(
        sheet: CharacterSheetState,
        statCode: String? = null,
        skillId: String? = null,
        dc: Int? = null,
        requestedAdvantage: AdvantageMode = AdvantageMode.NORMAL,
    ): CheckOutcome {
        val (mod, forcedDisadv) = computeCheckModifier(sheet, statCode, skillId)
        val effectiveAdvantage = when {
            requestedAdvantage == AdvantageMode.ADVANTAGE && forcedDisadv -> AdvantageMode.NORMAL
            forcedDisadv -> AdvantageMode.DISADVANTAGE
            else -> requestedAdvantage
        }
        val expr = if (mod >= 0) "1d20+$mod" else "1d20$mod"
        val result = diceEngine.roll(expr, effectiveAdvantage)
        val success = dc?.let {
            if (result.isNatural20) true else if (result.isNatural1) false else result.total >= it
        }
        return CheckOutcome(
            rollResult = result,
            modifierApplied = mod,
            dc = dc,
            success = success,
            margin = dc?.let { result.total - it },
        )
    }

    fun rollDamage(expression: String): DiceRollResult = diceEngine.roll(expression, AdvantageMode.NORMAL)

    fun applyHpDelta(
        sheet: CharacterSheetState,
        delta: Int,
        woundIdGenerator: () -> String,
    ): HpUpdateOutcome {
        val newHp = (sheet.hpCurrent + delta).coerceIn(0, sheet.hpMax)
        val damageTaken = if (delta < 0) -delta else 0
        val addedConditions = mutableSetOf<String>()
        if (newHp == 0) {
            addedConditions += "inconsciente"
        }

        var newWound: ActiveWound? = null
        var collapsed = false
        if (isWoundsEnabled && damageTaken > 0) {
            val heavyThreshold = max(1, (sheet.hpMax * ruleset.woundModule.heavyWoundThresholdFraction).toInt())
            val lightThreshold = max(1, (sheet.hpMax * ruleset.woundModule.lightWoundThresholdFraction).toInt())
            newWound = when {
                damageTaken >= heavyThreshold || newHp == 0 -> ActiveWound(
                    id = woundIdGenerator(),
                    label = "Golpe severo (-${damageTaken} PV)",
                    severity = WoundSeverity.HEAVY,
                )
                damageTaken >= lightThreshold -> ActiveWound(
                    id = woundIdGenerator(),
                    label = "Corte profundo (-${damageTaken} PV)",
                    severity = WoundSeverity.LIGHT,
                )
                else -> null
            }
            val totalWounds = sheet.wounds.size + if (newWound != null) 1 else 0
            if (totalWounds >= ruleset.woundModule.maxWoundsBeforeCollapse) {
                collapsed = true
                addedConditions += "inconsciente"
            }
        }

        return HpUpdateOutcome(
            newHp = newHp,
            newWound = newWound,
            addedConditions = addedConditions,
            collapsedByWounds = collapsed,
        )
    }

    fun applyStressDelta(
        sheet: CharacterSheetState,
        delta: Int,
    ): StressUpdateOutcome {
        if (!isStressEnabled) {
            return StressUpdateOutcome(
                newStress = sheet.stressCurrent,
                becameShaken = false,
                sufferedBreak = false,
                addedConditions = emptySet(),
            )
        }
        val maxStress = max(1, sheet.stressMax)
        val newStress = (sheet.stressCurrent + delta).coerceIn(0, maxStress)
        val added = mutableSetOf<String>()
        val shaken = newStress >= ruleset.stressModule.shakenThreshold
        val sufferedBreak = newStress >= min(maxStress, ruleset.stressModule.breakThreshold)
        if (shaken) added += "abalado"
        if (sufferedBreak) added += "amedrontado"
        return StressUpdateOutcome(
            newStress = newStress,
            becameShaken = shaken && sheet.stressCurrent < ruleset.stressModule.shakenThreshold,
            sufferedBreak = sufferedBreak && sheet.stressCurrent < min(maxStress, ruleset.stressModule.breakThreshold),
            addedConditions = added,
        )
    }

    fun applyRest(
        sheet: CharacterSheetState,
        longRest: Boolean,
    ): RestOutcome {
        return if (longRest) {
            val healed = sheet.hpMax - sheet.hpCurrent
            val relieved = if (isStressEnabled) {
                min(sheet.stressCurrent, ruleset.stressModule.longRestStressRelief)
            } else 0
            RestOutcome(
                newHp = sheet.hpMax,
                healedHp = healed,
                newStress = max(0, sheet.stressCurrent - relieved),
                relievedStress = relieved,
                clearedConditions = setOf("exausto", "abalado"),
                timeAdvanceMinutes = ruleset.longRestMinutes,
                restRoll = null,
            )
        } else {
            val conMod = attributeModifier(sheet.attributes["CON"] ?: 10)
            val roll = diceEngine.roll(ruleset.shortRestHealDice)
            val healAmount = max(1, roll.total + conMod)
            val newHp = min(sheet.hpMax, sheet.hpCurrent + healAmount)
            val relieved = if (isStressEnabled) {
                min(sheet.stressCurrent, ruleset.stressModule.shortRestStressRelief)
            } else 0
            RestOutcome(
                newHp = newHp,
                healedHp = newHp - sheet.hpCurrent,
                newStress = max(0, sheet.stressCurrent - relieved),
                relievedStress = relieved,
                clearedConditions = emptySet(),
                timeAdvanceMinutes = ruleset.shortRestMinutes,
                restRoll = roll,
            )
        }
    }

    fun startCombat(entries: List<CombatantEntry>): CombatTrackerState {
        val sorted = entries.sortedWith(
            compareByDescending<CombatantEntry> { it.initiative }
                .thenByDescending { it.isPlayerOrAlly }
                .thenBy { it.name }
        )
        return CombatTrackerState(
            isActive = sorted.isNotEmpty(),
            roundNumber = 1,
            activeIndex = 0,
            combatants = sorted,
        )
    }

    fun advanceTurn(state: CombatTrackerState): CombatTrackerState {
        if (!state.isActive || state.combatants.isEmpty()) return state
        val aliveIndices = state.combatants.indices.filter { state.combatants[it].hpCurrent > 0 }
        if (aliveIndices.isEmpty()) {
            return state.copy(isActive = false)
        }
        var nextIndex = (state.activeIndex + 1) % state.combatants.size
        var nextRound = state.roundNumber + if (nextIndex <= state.activeIndex) 1 else 0
        var guard = 0
        while (state.combatants[nextIndex].hpCurrent <= 0 && guard < state.combatants.size) {
            val prev = nextIndex
            nextIndex = (nextIndex + 1) % state.combatants.size
            if (nextIndex <= prev) nextRound++
            guard++
        }
        return state.copy(roundNumber = nextRound, activeIndex = nextIndex)
    }
}
