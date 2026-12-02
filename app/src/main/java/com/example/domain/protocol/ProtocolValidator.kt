package com.example.domain.protocol

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

sealed class ProtocolValidationResult {
    data class Valid(val response: ParsedMasterResponse) : ProtocolValidationResult()
    data class Invalid(
        val narrationOnly: String,
        val rawJsonAttempt: String,
        val errors: List<String>,
    ) : ProtocolValidationResult()
}

class ProtocolValidator(
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val payloadAdapter = moshi.adapter(StructuredTurnPayload::class.java)
    private val validRollKinds = setOf("CHECK", "SAVE", "ATTACK", "DAMAGE", "INITIATIVE")
    private val validVisibility = setOf("PLAYER_KNOWN", "DM_ONLY")
    private val validItemOps = setOf("ADD", "REMOVE", "USE", "EQUIP", "UNEQUIP")

    fun parseAndValidate(rawModelOutput: String): ProtocolValidationResult {
        val cleaned = ReasoningStripper.strip(rawModelOutput)
        val splitIndex = cleaned.indexOf(PROTOCOL_DELIMITER)
        if (splitIndex < 0) {
            return ProtocolValidationResult.Invalid(
                narrationOnly = cleaned,
                rawJsonAttempt = "",
                errors = listOf("Delimitador obrigatório '$PROTOCOL_DELIMITER' ausente na resposta."),
            )
        }

        val narration = cleaned.substring(0, splitIndex).trim()
        val afterDelimiter = cleaned.substring(splitIndex + PROTOCOL_DELIMITER.length).trim()
        val jsonBlock = unwrapMarkdownFence(afterDelimiter)

        if (narration.isBlank()) {
            return ProtocolValidationResult.Invalid(
                narrationOnly = "",
                rawJsonAttempt = jsonBlock,
                errors = listOf("A narração antes de '$PROTOCOL_DELIMITER' está vazia."),
            )
        }

        val payload = try {
            payloadAdapter.fromJson(jsonBlock)
        } catch (t: Throwable) {
            return ProtocolValidationResult.Invalid(
                narrationOnly = narration,
                rawJsonAttempt = jsonBlock,
                errors = listOf("JSON estruturado malformado: ${t.message ?: "erro de sintaxe"}"),
            )
        } ?: return ProtocolValidationResult.Invalid(
            narrationOnly = narration,
            rawJsonAttempt = jsonBlock,
            errors = listOf("Bloco JSON estruturado nulo."),
        )

        val errors = validateSemantics(payload)
        return if (errors.isEmpty()) {
            val normalizedPayload = payload.copy(
                suggestions = payload.suggestions.map { it.trim() }.filter { it.isNotEmpty() }.take(3)
            )
            ProtocolValidationResult.Valid(
                ParsedMasterResponse(
                    narration = narration,
                    payload = normalizedPayload,
                    rawJson = jsonBlock,
                )
            )
        } else {
            ProtocolValidationResult.Invalid(
                narrationOnly = narration,
                rawJsonAttempt = jsonBlock,
                errors = errors,
            )
        }
    }

    private fun validateSemantics(payload: StructuredTurnPayload): List<String> {
        val errors = mutableListOf<String>()
        for (roll in payload.rolls) {
            if (roll.id.isBlank()) errors += "Rolagem sem 'id'."
            if (roll.kind.uppercase() !in validRollKinds) {
                errors += "Tipo de rolagem inválido '${roll.kind}'. Use CHECK, SAVE, ATTACK, DAMAGE ou INITIATIVE."
            }
            if (roll.why.isBlank()) errors += "Rolagem '${roll.id}' sem motivo ('why')."
            if (roll.dc != null && roll.dc !in 1..40) {
                errors += "Dificuldade (dc=${roll.dc}) fora do intervalo válido 1..40."
            }
        }
        for (item in payload.state.items) {
            if (item.op.uppercase() !in validItemOps) {
                errors += "Operação de item inválida '${item.op}'. Use ADD, REMOVE, USE, EQUIP ou UNEQUIP."
            }
            if (item.name.isBlank()) errors += "Item sem nome em state.items."
            if (item.qty <= 0) errors += "Quantidade de item '${item.name}' deve ser > 0."
        }
        if (payload.state.timeAdvanceMin < 0) {
            errors += "time_advance_min não pode ser negativo."
        }
        for (fact in payload.facts) {
            if (fact.subj.isBlank() || fact.pred.isBlank() || fact.obj.isBlank()) {
                errors += "Fato incompleto: subj, pred e obj são obrigatórios."
            }
            if (fact.vis.uppercase() !in validVisibility) {
                errors += "Visibilidade de fato inválida '${fact.vis}'. Use PLAYER_KNOWN ou DM_ONLY."
            }
            if (fact.importance !in 1..10) {
                errors += "Importância do fato (${fact.importance}) deve estar entre 1 e 10."
            }
            if (!fact.supersedes.isNullOrBlank() && fact.supersedeReason.isNullOrBlank()) {
                errors += "Fato que substitui '${fact.supersedes}' exige 'supersede_reason'."
            }
        }
        for (clock in payload.clocks) {
            if (clock.id.isBlank()) errors += "Relógio sem 'id'."
            if (clock.advance < 0) errors += "Avanço de relógio '${clock.id}' não pode ser negativo."
        }
        return errors
    }

    fun buildRepairPrompt(invalidResult: ProtocolValidationResult.Invalid): String {
        return buildString {
            appendLine("Sua resposta anterior violou o esquema estruturado:")
            invalidResult.errors.forEach { appendLine("- $it") }
            appendLine()
            appendLine("Reenvie mantendo a mesma narração e corrigindo APENAS o bloco JSON após $PROTOCOL_DELIMITER.")
            if (invalidResult.rawJsonAttempt.isNotBlank()) {
                appendLine("JSON anterior com erro:")
                appendLine(invalidResult.rawJsonAttempt)
            }
        }
    }

    private fun unwrapMarkdownFence(text: String): String {
        val trimmed = text.trim()
        if (!trimmed.startsWith("```")) return trimmed
        val lines = trimmed.lines()
        return lines
            .drop(1)
            .dropLastWhile { it.trim() == "```" }
            .joinToString("\n")
            .trim()
    }
}
