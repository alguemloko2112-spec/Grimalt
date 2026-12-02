package com.example.domain.dice

import java.security.SecureRandom
import kotlin.math.max
import kotlin.math.min

fun interface RandomSource {
    fun nextInt(bound: Int): Int
}

object SecureRandomSource : RandomSource {
    private val secureRandom = SecureRandom()
    override fun nextInt(bound: Int): Int = secureRandom.nextInt(bound)
}

enum class AdvantageMode(val labelPtBr: String) {
    NORMAL("Normal"),
    ADVANTAGE("Vantagem"),
    DISADVANTAGE("Desvantagem"),
}

data class DieOutcome(
    val sides: Int,
    val value: Int,
    val kept: Boolean = true,
    val explodedFrom: Boolean = false,
)

data class DiceRollResult(
    val expression: String,
    val advantageMode: AdvantageMode,
    val outcomes: List<DieOutcome>,
    val flatModifier: Int,
    val total: Int,
    val isNatural20: Boolean,
    val isNatural1: Boolean,
)

class DiceParseException(message: String) : IllegalArgumentException(message)

class DiceEngine(
    private val randomSource: RandomSource = SecureRandomSource,
) {
    private val tokenRegex = Regex("""([+-]?)(\d*)d(\d+)(!)?(?:(kh|kl|dl)(\d+))?|([+-]?\d+)""", RegexOption.IGNORE_CASE)

    fun roll(
        expression: String,
        advantageMode: AdvantageMode = AdvantageMode.NORMAL,
    ): DiceRollResult {
        val normalized = expression.replace(" ", "").lowercase()
        if (normalized.isBlank()) {
            throw DiceParseException("Expressão de dados vazia.")
        }

        val matches = tokenRegex.findAll(normalized).toList()
        val rebuilt = matches.joinToString("") { it.value }
        if (matches.isEmpty() || rebuilt != normalized) {
            throw DiceParseException("Notação de dados inválida: '$expression'")
        }

        val allOutcomes = mutableListOf<DieOutcome>()
        var totalModifier = 0
        var totalFromDice = 0
        var firstD20Value: Int? = null

        for (match in matches) {
            val flatGroup = match.groups[7]?.value
            if (flatGroup != null) {
                totalModifier += flatGroup.toInt()
                continue
            }

            val sign = if (match.groups[1]?.value == "-") -1 else 1
            val count = match.groups[2]?.value?.takeIf { it.isNotEmpty() }?.toInt() ?: 1
            val sides = match.groups[3]?.value?.toInt()
                ?: throw DiceParseException("Número de lados ausente em '$expression'")
            val exploding = match.groups[4]?.value == "!"
            val filterOp = match.groups[5]?.value?.lowercase()
            val filterCount = match.groups[6]?.value?.toInt()

            if (count !in 1..100) {
                throw DiceParseException("Quantidade de dados fora do limite (1..100): $count")
            }
            if (sides !in 2..1000) {
                throw DiceParseException("Número de lados fora do limite (2..1000): $sides")
            }

            if (count == 1 && sides == 20 && advantageMode != AdvantageMode.NORMAL && filterOp == null && sign == 1) {
                val r1 = rollSingle(20)
                val r2 = rollSingle(20)
                val chosen = if (advantageMode == AdvantageMode.ADVANTAGE) max(r1, r2) else min(r1, r2)
                val r1Kept = r1 == chosen
                val r2Kept = !r1Kept && r2 == chosen
                allOutcomes += DieOutcome(20, r1, kept = r1Kept)
                allOutcomes += DieOutcome(20, r2, kept = r2Kept)
                totalFromDice += chosen
                if (firstD20Value == null) firstD20Value = chosen
                continue
            }

            val rolled = mutableListOf<DieOutcome>()
            for (i in 0 until count) {
                val initial = rollSingle(sides)
                rolled += DieOutcome(sides, initial, kept = true, explodedFrom = false)
                if (exploding && sides >= 2) {
                    var current = initial
                    var explosions = 0
                    while (current == sides && explosions < 20) {
                        current = rollSingle(sides)
                        rolled += DieOutcome(sides, current, kept = true, explodedFrom = true)
                        explosions++
                    }
                }
            }

            val adjusted = applyFilter(rolled, filterOp, filterCount)
            allOutcomes += adjusted
            val termSum = adjusted.filter { it.kept }.sumOf { it.value }
            totalFromDice += sign * termSum

            if (count == 1 && sides == 20 && sign == 1 && firstD20Value == null) {
                firstD20Value = adjusted.firstOrNull { it.kept }?.value
            }
        }

        val total = totalFromDice + totalModifier
        return DiceRollResult(
            expression = expression.trim(),
            advantageMode = advantageMode,
            outcomes = allOutcomes,
            flatModifier = totalModifier,
            total = total,
            isNatural20 = firstD20Value == 20,
            isNatural1 = firstD20Value == 1,
        )
    }

    private fun rollSingle(sides: Int): Int = randomSource.nextInt(sides) + 1

    private fun applyFilter(
        outcomes: List<DieOutcome>,
        filterOp: String?,
        filterCount: Int?,
    ): List<DieOutcome> {
        if (filterOp == null || filterCount == null) return outcomes
        val k = filterCount.coerceIn(0, outcomes.size)
        val indexedSorted = outcomes.withIndex().sortedBy { it.value.value }
        val keptIndices: Set<Int> = when (filterOp) {
            "kh" -> indexedSorted.takeLast(k).map { it.index }.toSet()
            "kl" -> indexedSorted.take(k).map { it.index }.toSet()
            "dl" -> indexedSorted.drop(k).map { it.index }.toSet()
            else -> outcomes.indices.toSet()
        }
        return outcomes.mapIndexed { idx, outcome ->
            outcome.copy(kept = idx in keptIndices)
        }
    }
}
