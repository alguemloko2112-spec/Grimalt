package com.example.domain.facts

import com.example.domain.protocol.StructuredTurnPayload

data class CanonicalFact(
    val id: String,
    val subject: String,
    val predicate: String,
    val objectValue: String,
    val importance: Int,
    val visibility: FactVisibility,
    val knownBy: Set<String>,
    val status: FactStatus = FactStatus.ACTIVE,
    val supersedesFactId: String? = null,
    val supersedeReason: String? = null,
    val originTurnIndex: Int,
)

enum class FactVisibility {
    PLAYER_KNOWN,
    DM_ONLY,
}

enum class FactStatus {
    ACTIVE,
    SUPERSEDED,
}

data class EntityLifecycleSnapshot(
    val id: String,
    val name: String,
    val isAlive: Boolean,
)

data class InvariantViolation(
    val code: String,
    val messagePtBr: String,
)

data class FactValidationReport(
    val isValid: Boolean,
    val violations: List<InvariantViolation>,
    val factsToSupersede: Map<String, String>,
)

class FactInvariantChecker {

    private val exclusivePredicates = setOf(
        "estado",
        "vivo_ou_morto",
        "local",
        "localizacao",
        "dono",
        "posse",
        "relacao",
        "lealdade",
    )

    fun validatePayloadInvariants(
        payload: StructuredTurnPayload,
        activeFacts: List<CanonicalFact>,
        knownEntities: List<EntityLifecycleSnapshot>,
    ): FactValidationReport {
        val violations = mutableListOf<InvariantViolation>()
        val toSupersede = mutableMapOf<String, String>()

        val deadEntitiesByIdOrName = buildMap<String, EntityLifecycleSnapshot> {
            knownEntities.filter { !it.isAlive }.forEach { entity ->
                put(entity.id.lowercase(), entity)
                put(entity.name.lowercase(), entity)
            }
        }
        val deadNamesFromFacts = activeFacts
            .filter {
                it.status == FactStatus.ACTIVE &&
                    it.predicate.normalizeKey() in setOf("estado", "vivo_ou_morto") &&
                    it.objectValue.normalizeKey() in setOf("morto", "morta", "falecido", "falecida", "destruido")
            }
            .map { it.subject.normalizeKey() }
            .toSet()

        val resurrectedSubjects = payload.facts
            .filter {
                !it.supersedes.isNullOrBlank() &&
                    !it.supersedeReason.isNullOrBlank() &&
                    it.obj.normalizeKey() in setOf("vivo", "viva", "ressuscitado", "ressuscitada")
            }
            .map { it.subj.normalizeKey() }
            .toSet()

        for (npcDelta in payload.npcs) {
            val key = npcDelta.id.normalizeKey()
            val deadSnapshot = deadEntitiesByIdOrName[key]
            val isDeadByEntity = deadSnapshot != null
            val isDeadByFact = key in deadNamesFromFacts || (deadSnapshot?.name?.normalizeKey() in deadNamesFromFacts)
            val isResurrected = key in resurrectedSubjects || (deadSnapshot?.name?.normalizeKey() in resurrectedSubjects)
            if ((isDeadByEntity || isDeadByFact) && !isResurrected) {
                violations += InvariantViolation(
                    code = "DEAD_NPC_ACTION",
                    messagePtBr = "Entidade morta '${npcDelta.id}' não pode agir ou sofrer mudança sem fato explícito de ressurreição.",
                )
            }
        }

        for (hpDelta in payload.state.hp) {
            val key = hpDelta.who.normalizeKey()
            if (key != "player" && key != "jogador") {
                val deadSnapshot = deadEntitiesByIdOrName[key]
                val isDead = deadSnapshot != null || key in deadNamesFromFacts
                val isResurrected = key in resurrectedSubjects || (deadSnapshot?.name?.normalizeKey() in resurrectedSubjects)
                if (isDead && !isResurrected) {
                    violations += InvariantViolation(
                        code = "DEAD_ENTITY_HP_DELTA",
                        messagePtBr = "Entidade morta '${hpDelta.who}' não pode receber delta de PV sem fato explícito de ressurreição.",
                    )
                }
            }
        }

        val activeFactById = activeFacts.filter { it.status == FactStatus.ACTIVE }.associateBy { it.id }

        for (newFact in payload.facts) {
            if (!newFact.supersedes.isNullOrBlank()) {
                val target = activeFactById[newFact.supersedes]
                if (target == null) {
                    violations += InvariantViolation(
                        code = "UNKNOWN_SUPERSEDE_TARGET",
                        messagePtBr = "Fato antigo '${newFact.supersedes}' não encontrado entre fatos ativos para substituição.",
                    )
                } else if (newFact.supersedeReason.isNullOrBlank()) {
                    violations += InvariantViolation(
                        code = "MISSING_SUPERSEDE_REASON",
                        messagePtBr = "Substituição do fato '${newFact.supersedes}' exige motivo explícito.",
                    )
                } else {
                    toSupersede[target.id] = newFact.supersedeReason.trim()
                }
                continue
            }

            val normPred = newFact.pred.normalizeKey()
            if (normPred in exclusivePredicates) {
                val conflicting = activeFacts.firstOrNull { existing ->
                    existing.status == FactStatus.ACTIVE &&
                        existing.subject.normalizeKey() == newFact.subj.normalizeKey() &&
                        existing.predicate.normalizeKey() == normPred &&
                        existing.objectValue.normalizeKey() != newFact.obj.normalizeKey()
                }
                if (conflicting != null) {
                    violations += InvariantViolation(
                        code = "SILENT_CONTRADICTION",
                        messagePtBr = "Contradição silenciosa detectada para (${newFact.subj}, ${newFact.pred}): já existe '${conflicting.objectValue}' (id=${conflicting.id}). Use 'supersedes' com motivo explícito.",
                    )
                }
            }
        }

        return FactValidationReport(
            isValid = violations.isEmpty(),
            violations = violations,
            factsToSupersede = toSupersede,
        )
    }

    fun filterForPlayerJournal(facts: List<CanonicalFact>): List<CanonicalFact> {
        return facts.filter { it.status == FactStatus.ACTIVE && it.visibility == FactVisibility.PLAYER_KNOWN }
    }

    fun filterForSceneNpcKnowledge(
        facts: List<CanonicalFact>,
        sceneParticipantIds: Set<String>,
    ): List<CanonicalFact> {
        if (sceneParticipantIds.isEmpty()) return emptyList()
        val normalizedParticipants = sceneParticipantIds.map { it.lowercase() }.toSet()
        return facts.filter { fact ->
            fact.status == FactStatus.ACTIVE && fact.knownBy.any { knower ->
                val norm = knower.lowercase()
                norm == "all" || norm in normalizedParticipants
            }
        }
    }

    private fun String.normalizeKey(): String =
        lowercase()
            .trim()
            .replace("á", "a")
            .replace("à", "a")
            .replace("ã", "a")
            .replace("â", "a")
            .replace("é", "e")
            .replace("ê", "e")
            .replace("í", "i")
            .replace("ó", "o")
            .replace("ô", "o")
            .replace("õ", "o")
            .replace("ú", "u")
            .replace("ç", "c")
}
