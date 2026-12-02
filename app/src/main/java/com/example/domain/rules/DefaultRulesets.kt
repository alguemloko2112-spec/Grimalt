package com.example.domain.rules

object DefaultRulesets {
    const val HYBRID_D20_ID = "hybrid_d20_ptbr"

    val HYBRID_D20_JSON = """
    {
      "id": "hybrid_d20_ptbr",
      "name": "Híbrido d20 — Clássico & Sombrio",
      "version": "1.0.0",
      "description": "Sistema d20 clássico em português com aspectos opcionais de Ferimentos Graves e Estresse.",
      "schemaVersion": 1,
      "mechanicType": "D20_MODULAR",
      "attributes": [
        { "code": "FOR", "name": "Força", "defaultValue": 12 },
        { "code": "DES", "name": "Destreza", "defaultValue": 12 },
        { "code": "CON", "name": "Constituição", "defaultValue": 12 },
        { "code": "INT", "name": "Inteligência", "defaultValue": 10 },
        { "code": "SAB", "name": "Sabedoria", "defaultValue": 10 },
        { "code": "CAR", "name": "Carisma", "defaultValue": 10 }
      ],
      "skills": [
        { "id": "atletismo", "name": "Atletismo", "attribute": "FOR" },
        { "id": "acrobacia", "name": "Acrobacia", "attribute": "DES" },
        { "id": "furtividade", "name": "Furtividade", "attribute": "DES" },
        { "id": "ladinagem", "name": "Ladinagem", "attribute": "DES" },
        { "id": "arcanismo", "name": "Arcanismo", "attribute": "INT" },
        { "id": "historia", "name": "História", "attribute": "INT" },
        { "id": "investigacao", "name": "Investigação", "attribute": "INT" },
        { "id": "natureza", "name": "Natureza", "attribute": "INT" },
        { "id": "religiao", "name": "Religião", "attribute": "INT" },
        { "id": "intuicao", "name": "Intuição", "attribute": "SAB" },
        { "id": "medicina", "name": "Medicina", "attribute": "SAB" },
        { "id": "percepcao", "name": "Percepção", "attribute": "SAB" },
        { "id": "sobrevivencia", "name": "Sobrevivência", "attribute": "SAB" },
        { "id": "atuacao", "name": "Atuação", "attribute": "CAR" },
        { "id": "enganacao", "name": "Enganação", "attribute": "CAR" },
        { "id": "intimidacao", "name": "Intimidação", "attribute": "CAR" },
        { "id": "persuasao", "name": "Persuasão", "attribute": "CAR" }
      ],
      "baseDefense": 10,
      "defenseAttribute": "DES",
      "carryCapacityPerStr": 5.0,
      "shortRestHealDice": "1d8",
      "shortRestMinutes": 60,
      "longRestMinutes": 480,
      "woundModule": {
        "moduleId": "wounds",
        "enabledByDefault": true,
        "lightWoundThresholdFraction": 0.25,
        "heavyWoundThresholdFraction": 0.50,
        "lightWoundPenalty": -1,
        "heavyWoundPenalty": -3,
        "maxWoundsBeforeCollapse": 4
      },
      "stressModule": {
        "moduleId": "stress",
        "enabledByDefault": true,
        "baseMaxStress": 10,
        "shakenThreshold": 6,
        "breakThreshold": 10,
        "shortRestStressRelief": 2,
        "longRestStressRelief": 5
      },
      "conditions": [
        { "id": "caido", "name": "Caído", "checkPenalty": -2, "disadvantageOnChecks": false },
        { "id": "envenenado", "name": "Envenenado", "checkPenalty": 0, "disadvantageOnChecks": true },
        { "id": "amedrontado", "name": "Amedrontado", "checkPenalty": 0, "disadvantageOnChecks": true },
        { "id": "atordoado", "name": "Atordoado", "checkPenalty": -4, "disadvantageOnChecks": true },
        { "id": "exausto", "name": "Exausto", "checkPenalty": -2, "disadvantageOnChecks": false },
        { "id": "sobrecarregado", "name": "Sobrecarregado", "checkPenalty": -2, "disadvantageOnChecks": true },
        { "id": "abalado", "name": "Abalado", "checkPenalty": -1, "disadvantageOnChecks": false },
        { "id": "inconsciente", "name": "Inconsciente", "checkPenalty": -10, "disadvantageOnChecks": true }
      ]
    }
    """.trimIndent()
}
