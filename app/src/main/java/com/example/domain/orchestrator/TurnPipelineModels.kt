package com.example.domain.orchestrator

import com.example.data.db.entities.RollLogEntity
import com.example.domain.dice.AdvantageMode
import com.example.domain.protocol.RollRequestDto
import com.example.domain.rules.CheckOutcome

data class PendingRollRequest(
    val request: RollRequestDto,
    val suggestedExpression: String,
    val advantageMode: AdvantageMode,
)

data class ResolvedRollEntry(
    val request: RollRequestDto,
    val outcome: CheckOutcome,
    val logEntity: RollLogEntity,
)

data class PendingRollSession(
    val campaignId: String,
    val sessionId: String,
    val turnIndex: Int,
    val playerAction: String,
    val initialNarration: String,
    val providerSwitched: Boolean,
    val pendingRolls: List<PendingRollRequest>,
)

sealed class TurnStepResult {
    data class AwaitingPlayerRolls(
        val pending: PendingRollSession,
        val providerLabel: String,
    ) : TurnStepResult()

    data class Committed(
        val turnIndex: Int,
        val narration: String,
        val suggestions: List<String>,
        val rollsExecuted: List<ResolvedRollEntry>,
        val providerLabel: String,
        val modelId: String,
        val totalTokens: Int,
        val latencyMs: Long,
        val warnings: List<String>,
        val sceneEnded: Boolean,
    ) : TurnStepResult()

    data class DeferredFailure(
        val errorPtBr: String,
        val warnings: List<String>,
        val spendingCapReached: Boolean = false,
    ) : TurnStepResult()
}
