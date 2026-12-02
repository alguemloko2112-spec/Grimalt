package com.example.domain.orchestrator

import com.example.data.db.GrimorioDatabase
import com.example.data.db.entities.GameEntityRecord
import com.example.data.db.entities.SummaryEntity
import com.example.domain.context.TokenEstimator
import com.example.domain.llm.LlmRequestPayload
import com.example.domain.llm.ProviderRouter
import com.example.domain.llm.RouterOutcome
import com.example.domain.llm.TaskRole
import com.squareup.moshi.JsonClass
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.UUID

@JsonClass(generateAdapter = true)
data class ExtractedMaintenanceDto(
    val summary: String = "",
    val open_hooks: List<String> = emptyList(),
    val entities: List<ExtractedEntityDto> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class ExtractedEntityDto(
    val kind: String = "NPC",
    val name: String = "",
    val description: String = "",
    val importance: Int = 5,
)

class MaintenanceCoordinator(
    private val db: GrimorioDatabase,
    private val providerRouter: ProviderRouter,
    private val tokenEstimator: TokenEstimator,
    private val moshi: Moshi,
    private val coherenceAuditor: CoherenceAuditor? = null,
    private val backgroundScope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) {
    private val maintenanceAdapter = moshi.adapter(ExtractedMaintenanceDto::class.java)
    private val stringListAdapter = moshi.adapter<List<String>>(
        Types.newParameterizedType(List::class.java, String::class.java)
    )

    fun scheduleCompactionIfNeeded(
        campaignId: String,
        sessionId: String,
        sceneEnded: Boolean,
        sceneSummaryHint: String?,
        currentTurnIndex: Int,
    ) {
        backgroundScope.launch {
            runCompactionNow(campaignId, sessionId, sceneEnded, sceneSummaryHint, currentTurnIndex)
        }
    }

    suspend fun runCompactionNow(
        campaignId: String,
        sessionId: String,
        sceneEnded: Boolean,
        sceneSummaryHint: String?,
        currentTurnIndex: Int,
    ) {
        val recentTurns = db.campaignDao().getRecentActiveTurns(campaignId, 10)
            .sortedBy { it.turnIndex }
        if (recentTurns.isEmpty()) return

        val fromTurn = recentTurns.first().turnIndex
        val toTurn = recentTurns.last().turnIndex
        val transcript = recentTurns.joinToString("\n") { t ->
            "T${t.turnIndex} Jogador: ${t.playerAction}\nT${t.turnIndex} Mestre: ${t.narration.take(360)}"
        }

        val prompt = buildString {
            appendLine("Resuma os turnos T$fromTurn..T$toTurn no modelo fixo (até 120 tokens):")
            appendLine("Quem, onde, o que aconteceu, decisões, consequências, mudanças de relação e até 5 ganchos abertos.")
            if (!sceneSummaryHint.isNullOrBlank()) {
                appendLine("Dica de cena do mestre: $sceneSummaryHint")
            }
            appendLine()
            appendLine("Responda APENAS JSON válido no formato:")
            appendLine("""{"summary":"...","open_hooks":["..."],"entities":[{"kind":"NPC|LOCATION|FACTION|QUEST","name":"...","description":"...","importance":5}]}""")
            appendLine()
            appendLine(transcript)
        }

        val outcome = providerRouter.execute(campaignId, sessionId, null, TaskRole.SUMMARY) { _, _ ->
            LlmRequestPayload(
                taskRole = TaskRole.SUMMARY,
                systemPromptPrefix = "Você é um arquivista conciso de RPG em português. Retorne apenas JSON válido.",
                dynamicMemoryContext = "",
                historyMessages = emptyList(),
                userPrompt = prompt,
                maxOutputTokens = 350,
                temperature = 0.2,
                preferJsonMode = true,
            )
        }

        val extracted = if (outcome is RouterOutcome.Success) {
            parseExtracted(outcome.response.text)
        } else null

        val summaryText = extracted?.summary?.takeIf { it.isNotBlank() }
            ?: sceneSummaryHint?.takeIf { it.isNotBlank() }
            ?: "Turnos $fromTurn-$toTurn: ${recentTurns.last().narration.take(180)}"
        val hooks = extracted?.open_hooks?.filter { it.isNotBlank() }?.take(5).orEmpty()

        val now = System.currentTimeMillis()
        db.campaignDao().insertSummary(
            SummaryEntity(
                id = UUID.randomUUID().toString(),
                campaignId = campaignId,
                sessionId = sessionId,
                tier = "SCENE",
                fromTurnIndex = fromTurn,
                toTurnIndex = toTurn,
                content = summaryText,
                openHooksJson = stringListAdapter.toJson(hooks),
                tokenEstimate = tokenEstimator.estimate(summaryText),
                createdAtEpochMs = now,
            )
        )

        // Upsert newly discovered entities for FTS5 lorebook
        val existingNames = db.worldDao().getEntities(campaignId).map { it.name.lowercase() }.toSet()
        extracted?.entities.orEmpty()
            .filter { it.name.isNotBlank() && it.name.lowercase() !in existingNames }
            .forEach { ent ->
                db.worldDao().upsertEntity(
                    GameEntityRecord(
                        id = UUID.randomUUID().toString(),
                        campaignId = campaignId,
                        kind = ent.kind.uppercase().ifBlank { "NPC" },
                        name = ent.name.trim(),
                        aliasesJson = "[]",
                        tagsJson = "[]",
                        cardJson = ent.description.trim(),
                        isAlive = true,
                        isPinned = false,
                        importance = ent.importance.coerceIn(1, 10),
                        lastSeenTurnIndex = currentTurnIndex,
                        updatedAtEpochMs = now,
                    )
                )
            }

        // Promote to SESSION summary every 3 scene summaries
        val scenes = db.campaignDao().getLatestSummariesByTier(campaignId, "SCENE", 6)
        if (sceneEnded && scenes.size >= 3) {
            val combined = scenes.take(3).reversed().joinToString(" ") { it.content }.take(900)
            db.campaignDao().insertSummary(
                SummaryEntity(
                    id = UUID.randomUUID().toString(),
                    campaignId = campaignId,
                    sessionId = sessionId,
                    tier = "SESSION",
                    fromTurnIndex = scenes.take(3).minOf { it.fromTurnIndex },
                    toTurnIndex = scenes.take(3).maxOf { it.toTurnIndex },
                    content = combined,
                    openHooksJson = stringListAdapter.toJson(hooks),
                    tokenEstimate = tokenEstimator.estimate(combined),
                    createdAtEpochMs = now,
                )
            )
        }

        // Background coherence audit at scene end or every 10 turns
        if (coherenceAuditor != null && (sceneEnded || currentTurnIndex % 10 == 0)) {
            try {
                coherenceAuditor.runAudit(campaignId, useAiIfAvailable = true)
            } catch (_: Throwable) {
                // Non-fatal background audit
            }
        }
    }

    suspend fun buildAnteriormenteRecap(campaignId: String): String {
        val campaign = db.campaignDao().getCampaign(campaignId) ?: return ""
        val sessionSummaries = db.campaignDao().getLatestSummariesByTier(campaignId, "SESSION", 1)
        val sceneSummaries = db.campaignDao().getLatestSummariesByTier(campaignId, "SCENE", 2)
        val recentTurns = db.campaignDao().getRecentActiveTurns(campaignId, 2).sortedBy { it.turnIndex }

        if (sessionSummaries.isEmpty() && sceneSummaries.isEmpty() && recentTurns.isEmpty()) {
            return "Sua jornada em \"${campaign.title}\" está prestes a começar em ${campaign.currentLocationName}."
        }

        return buildString {
            appendLine("Anteriormente em ${campaign.title}...")
            sessionSummaries.firstOrNull()?.let {
                appendLine()
                appendLine(it.content)
            }
            if (sceneSummaries.isNotEmpty()) {
                appendLine()
                sceneSummaries.reversed().forEach { appendLine("• ${it.content}") }
            } else if (recentTurns.isNotEmpty()) {
                appendLine()
                recentTurns.forEach { appendLine("• T${it.turnIndex}: ${it.narration.take(180)}...") }
            }
        }.trim()
    }

    private fun parseExtracted(raw: String): ExtractedMaintenanceDto? {
        val cleaned = raw.trim()
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        return try {
            maintenanceAdapter.fromJson(cleaned)
        } catch (_: Throwable) {
            null
        }
    }
}
