package com.example.domain.rules

import com.squareup.moshi.JsonClass

@JsonClass(generateAdapter = true)
data class RulesetPack(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val attributes: List<AttributeDef>,
    val skills: List<SkillDef>,
    val baseDefense: Int = 10,
    val defenseAttribute: String = "DES",
    val carryCapacityPerStr: Double = 5.0,
    val shortRestHealDice: String = "1d8",
    val shortRestMinutes: Int = 60,
    val longRestMinutes: Int = 480,
    val woundModule: WoundModuleConfig = WoundModuleConfig(),
    val stressModule: StressModuleConfig = StressModuleConfig(),
    val conditions: List<ConditionDef> = emptyList(),
    val schemaVersion: Int = 1,
    val mechanicType: String = "D20_MODULAR",
)

@JsonClass(generateAdapter = true)
data class AttributeDef(
    val code: String,
    val name: String,
    val defaultValue: Int = 10,
)

@JsonClass(generateAdapter = true)
data class SkillDef(
    val id: String,
    val name: String,
    val attribute: String,
)

@JsonClass(generateAdapter = true)
data class WoundModuleConfig(
    val moduleId: String = "wounds",
    val enabledByDefault: Boolean = true,
    val lightWoundThresholdFraction: Double = 0.25,
    val heavyWoundThresholdFraction: Double = 0.50,
    val lightWoundPenalty: Int = -1,
    val heavyWoundPenalty: Int = -3,
    val maxWoundsBeforeCollapse: Int = 4,
)

@JsonClass(generateAdapter = true)
data class StressModuleConfig(
    val moduleId: String = "stress",
    val enabledByDefault: Boolean = true,
    val baseMaxStress: Int = 10,
    val shakenThreshold: Int = 6,
    val breakThreshold: Int = 10,
    val shortRestStressRelief: Int = 2,
    val longRestStressRelief: Int = 5,
)

@JsonClass(generateAdapter = true)
data class ConditionDef(
    val id: String,
    val name: String,
    val checkPenalty: Int = 0,
    val disadvantageOnChecks: Boolean = false,
)

enum class RuleModuleFlag(val id: String, val labelPtBr: String, val descriptionPtBr: String) {
    CLASSIC_D20(
        id = "classic_d20",
        labelPtBr = "Núcleo d20 Clássico",
        descriptionPtBr = "Atributos, perícias, PV, defesa, iniciativa e carga.",
    ),
    WOUNDS(
        id = "wounds",
        labelPtBr = "Ferimentos Graves",
        descriptionPtBr = "Golpes fortes causam lesões persistentes que penalizam testes até tratamento.",
    ),
    STRESS(
        id = "stress",
        labelPtBr = "Estresse e Ruptura",
        descriptionPtBr = "Medo, horrores e exaustão acumulam estresse com risco de Abalo ou Colapso.",
    ),
}
