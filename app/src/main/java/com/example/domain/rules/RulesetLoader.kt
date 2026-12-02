package com.example.domain.rules

import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory

sealed class RulesetLoadResult {
    data class Success(val ruleset: RulesetPack) : RulesetLoadResult()
    data class Error(val messagePtBr: String) : RulesetLoadResult()
}

class RulesetLoader(
    private val moshi: Moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build(),
) {
    private val adapter = moshi.adapter(RulesetPack::class.java)

    fun loadDefault(): RulesetPack {
        return when (val result = parseAndValidate(DefaultRulesets.HYBRID_D20_JSON)) {
            is RulesetLoadResult.Success -> result.ruleset
            is RulesetLoadResult.Error -> error("Falha ao carregar regras padrão: ${result.messagePtBr}")
        }
    }

    fun parseAndValidate(json: String): RulesetLoadResult {
        if (json.isBlank()) {
            return RulesetLoadResult.Error("O arquivo JSON de regras está vazio.")
        }
        val parsed = try {
            adapter.fromJson(json)
        } catch (t: Throwable) {
            return RulesetLoadResult.Error("JSON inválido: ${t.message ?: "erro de sintaxe"}")
        } ?: return RulesetLoadResult.Error("Não foi possível interpretar o pacote de regras.")

        if (parsed.id.isBlank() || parsed.name.isBlank()) {
            return RulesetLoadResult.Error("O pacote precisa definir 'id' e 'name' não vazios.")
        }
        if (parsed.attributes.isEmpty()) {
            return RulesetLoadResult.Error("O pacote precisa definir ao menos 1 atributo.")
        }
        val attrCodes = parsed.attributes.map { it.code.uppercase() }.toSet()
        if (parsed.defenseAttribute.uppercase() !in attrCodes) {
            return RulesetLoadResult.Error("Atributo de defesa '${parsed.defenseAttribute}' não existe em attributes.")
        }
        for (skill in parsed.skills) {
            if (skill.attribute.uppercase() !in attrCodes) {
                return RulesetLoadResult.Error(
                    "Perícia '${skill.name}' referencia atributo inexistente '${skill.attribute}'."
                )
            }
        }
        if (parsed.carryCapacityPerStr <= 0.0) {
            return RulesetLoadResult.Error("carryCapacityPerStr deve ser maior que zero.")
        }
        if (parsed.stressModule.baseMaxStress <= 0) {
            return RulesetLoadResult.Error("baseMaxStress deve ser maior que zero.")
        }
        return RulesetLoadResult.Success(parsed)
    }

    fun toJson(ruleset: RulesetPack): String = adapter.toJson(ruleset)
}
