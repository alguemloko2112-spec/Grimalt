package com.example.domain.protocol

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass

const val PROTOCOL_DELIMITER = "---GRIMORIO_JSON---"

@JsonClass(generateAdapter = true)
data class RollRequestDto(
    val id: String,
    val kind: String,
    val stat: String? = null,
    val skill: String? = null,
    val dc: Int? = null,
    val adv: String? = null,
    val why: String,
)

@JsonClass(generateAdapter = true)
data class HpDeltaDto(
    val who: String,
    val delta: Int,
)

@JsonClass(generateAdapter = true)
data class StressDeltaDto(
    val who: String,
    val delta: Int,
)

@JsonClass(generateAdapter = true)
data class ItemOpDto(
    val op: String,
    val name: String,
    val qty: Int = 1,
    val weight: Double? = null,
)

@JsonClass(generateAdapter = true)
data class StateDeltaDto(
    val hp: List<HpDeltaDto> = emptyList(),
    val stress: List<StressDeltaDto> = emptyList(),
    val items: List<ItemOpDto> = emptyList(),
    val location: String? = null,
    @Json(name = "time_advance_min") val timeAdvanceMin: Int = 0,
    val conditions: List<String> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class FactDeltaDto(
    val subj: String,
    val pred: String,
    val obj: String,
    val vis: String = "PLAYER_KNOWN",
    val importance: Int = 5,
    @Json(name = "known_by") val knownBy: List<String> = listOf("PLAYER"),
    val supersedes: String? = null,
    @Json(name = "supersede_reason") val supersedeReason: String? = null,
)

@JsonClass(generateAdapter = true)
data class NpcDeltaDto(
    val id: String,
    @Json(name = "attitude_delta") val attitudeDelta: Int = 0,
    val note: String? = null,
)

@JsonClass(generateAdapter = true)
data class ClockDeltaDto(
    val id: String,
    val advance: Int = 1,
)

@JsonClass(generateAdapter = true)
data class SceneSignalDto(
    val end: Boolean = false,
    val summary: String? = null,
)

@JsonClass(generateAdapter = true)
data class StructuredTurnPayload(
    val rolls: List<RollRequestDto> = emptyList(),
    val state: StateDeltaDto = StateDeltaDto(),
    val facts: List<FactDeltaDto> = emptyList(),
    val npcs: List<NpcDeltaDto> = emptyList(),
    val clocks: List<ClockDeltaDto> = emptyList(),
    val suggestions: List<String> = emptyList(),
    val scene: SceneSignalDto = SceneSignalDto(),
)

data class ParsedMasterResponse(
    val narration: String,
    val payload: StructuredTurnPayload,
    val rawJson: String,
)
