package com.example.domain.orchestrator

import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.EventEntity
import com.example.domain.llm.LlmRequestPayload
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.RouterOutcome
import com.example.domain.llm.TaskRole
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import java.util.UUID

@JsonClass(generateAdapter = true)
data class AuditIssueDto(
    val severity: String = "MEDIA", // ALTA, MEDIA, BAIXA
    val description: String = "",
    val suggestedFix: String = "",
)

@JsonClass(generateAdapter = true)
data class AuditReportDto(
    val issues: List<AuditIssueDto> = emptyList(),
)

data class AuditExecutionResult(
    val issues: List<AuditIssueDto>,
    val usedAiModel: Boolean,
)

class CoherenceAuditor(
    private val db: GrimorioDatabase,
    private val providerRouter: ProviderRouter,
    private val moshi: Moshi,
) {
    private val reportAdapter = moshi.adapter(AuditReportDto::class.java)

    suspend fun runAudit(
        campaignId: String,
        useAiIfAvailable: Boolean = true,
    ): AuditExecutionResult {
        val campaign = db.campaignDao().getCampaign(campaignId)
            ?: return AuditExecutionResult(emptyList(), usedAiModel = false)
        val activeFacts = db.worldDao().getActiveFacts(campaignId)
        val entities = db.worldDao().getEntities(campaignId)
        val recentTurns = db.campaignDao().getRecentActiveTurns(campaignId, 5).sortedBy { it.turnIndex }
        val player = db.characterDao().getPlayerCharacter(campaignId)

        val issues = mutableListOf<AuditIssueDto>()

        // 1. Deterministic offline checks (0 tokens)
        if (player != null) {
            if (player.hpCurrent < 0 || player.hpCurrent > player.hpMax) {
                issues += AuditIssueDto(
                    severity = "ALTA",
                    description = "PV de ${player.name} fora dos limites (${player.hpCurrent}/${player.hpMax}).",
                    suggestedFix = "Ajustar PV na Ficha para 0..${player.hpMax}.",
                )
            }
        }

        // Check dead NPCs appearing alive in recent narration without resurrection keyword
        val deadNpcs = entities.filter { it.kind == "NPC" && !it.isAlive }
        val latestTurn = recentTurns.lastOrNull()
        if (latestTurn != null && deadNpcs.isNotEmpty()) {
            val lowerNarration = latestTurn.narration.lowercase()
            deadNpcs.forEach { dead ->
                val deadName = dead.name.lowercase()
                if (deadName.length >= 3 &&
                    lowerNarration.contains(deadName) &&
                    !lowerNarration.contains("cadáver") &&
                    !lowerNarration.contains("túmulo") &&
                    !lowerNarration.contains("memória") &&
                    !lowerNarration.contains("espírito") &&
                    !lowerNarration.contains("ressuscit")
                ) {
                    issues += AuditIssueDto(
                        severity = "MEDIA",
                        description = "NPC marcado como morto ('${dead.name}') foi citado no turno ${latestTurn.turnIndex}.",
                        suggestedFix = "Confirmar se foi apenas menção/memória ou se houve inconsistência narrativa.",
                    )
                }
            }
        }

        // Check conflicting active facts on identical subject+predicate
        val groupedFacts = activeFacts.groupBy { "${it.subject.trim().lowercase()}::${it.predicate.trim().lowercase()}" }
        groupedFacts.forEach { (_, list) ->
            val distinctVals = list.map { it.objectValue.trim().lowercase() }.distinct()
            if (distinctVals.size > 1 && list.first().predicate.lowercase() in setOf("estado", "local", "status", "lealdade")) {
                issues += AuditIssueDto(
                    severity = "MEDIA",
                    description = "Fatos ativos possivelmente conflitantes para '${list.first().subject} (${list.first().predicate})': ${list.joinToString(" vs ") { it.objectValue }}.",
                    suggestedFix = "Substituir o fato antigo usando 'supersedes' no próximo turno ou corrigir manualmente.",
                )
            }
        }

        var usedAi = false
        if (useAiIfAvailable && recentTurns.isNotEmpty()) {
            val prompt = buildString {
                appendLine("Audite a coerência desta campanha de RPG solo em pt-BR. Aponte APENAS contradições reais (ex: NPC morto agindo vivo, local impossível, fato canônico quebrado). Se estiver tudo coerente, retorne issues: [].")
                appendLine("Local atual: ${campaign.currentLocationName}")
                appendLine("Fatos ativos (top 15):")
                activeFacts.take(15).forEach { appendLine("- ${it.subject} | ${it.predicate}: ${it.objectValue}") }
                appendLine("NPCs mortos: ${deadNpcs.joinToString(", ") { it.name }.ifBlank { "nenhum" }}")
                appendLine("Últimos turnos:")
                recentTurns.forEach { appendLine("T${it.turnIndex}: ${it.playerAction} -> ${it.narration.take(260)}") }
                appendLine()
                appendLine("""Responda apenas JSON: {"issues":[{"severity":"ALTA|MEDIA|BAIXA","description":"...","suggestedFix":"..."}]}""")
            }

            val session = db.campaignDao().getActiveSession(campaignId)
            val outcome = providerRouter.execute(campaignId, session?.id, latestTurn?.id, TaskRole.AUDITOR) { _, _ ->
                LlmRequestPayload(
                    taskRole = TaskRole.AUDITOR,
                    systemPromptPrefix = "Você é o Auditor de Coerência de RPG. Retorne apenas JSON válido.",
                    dynamicMemoryContext = "",
                    historyMessages = emptyList(),
                    userPrompt = prompt,
                    maxOutputTokens = 320,
                    temperature = 0.1,
                    preferJsonMode = true,
                )
            }
            if (outcome is RouterOutcome.Success) {
                usedAi = true
                parseReport(outcome.response.text)?.issues.orEmpty()
                    .filter { it.description.isNotBlank() }
                    .forEach { aiIssue ->
                        if (issues.none { it.description.equals(aiIssue.description, ignoreCase = true) }) {
                            issues += aiIssue
                        }
                    }
            }
        }

        if (issues.isNotEmpty()) {
            val session = db.campaignDao().getActiveSession(campaignId)
            val turnIdx = latestTurn?.turnIndex ?: 0
            db.campaignDao().insertEvents(
                listOf(
                    EventEntity(
                        id = UUID.randomUUID().toString(),
                        campaignId = campaignId,
                        sessionId = session?.id ?: "audit",
                        turnId = latestTurn?.id ?: "audit-$turnIdx",
                        turnIndex = turnIdx,
                        eventType = "COHERENCE_AUDIT",
                        payloadJson = """{"issueCount":${issues.size}}""",
                        searchableText = "Auditoria de coerência: ${issues.joinToString("; ") { it.description }}",
                        importance = 6,
                        createdAtEpochMs = System.currentTimeMillis(),
                    )
                )
            )
        }

        return AuditExecutionResult(issues = issues, usedAiModel = usedAi)
    }

    private fun parseReport(raw: String): AuditReportDto? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        return try {
            reportAdapter.fromJson(cleaned)
        } catch (_: Throwable) {
            null
        }
    }
}
