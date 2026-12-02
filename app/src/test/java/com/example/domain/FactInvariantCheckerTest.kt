package com.example.domain

import com.example.domain.facts.CanonicalFact
import com.example.domain.facts.EntityLifecycleSnapshot
import com.example.domain.facts.FactInvariantChecker
import com.example.domain.facts.FactVisibility
import com.example.domain.protocol.FactDeltaDto
import com.example.domain.protocol.NpcDeltaDto
import com.example.domain.protocol.StructuredTurnPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FactInvariantCheckerTest {

    private val checker = FactInvariantChecker()

    @Test
    fun `dead npc cannot act without resurrection fact`() {
        val payload = StructuredTurnPayload(
            npcs = listOf(NpcDeltaDto(id = "npc-1", attitudeDelta = -10, note = "Grita ameaças")),
        )
        val report = checker.validatePayloadInvariants(
            payload = payload,
            activeFacts = emptyList(),
            knownEntities = listOf(EntityLifecycleSnapshot("npc-1", "Barão Malakor", isAlive = false)),
        )
        assertFalse(report.isValid)
        assertTrue(report.violations.any { it.code == "DEAD_NPC_ACTION" })
    }

    @Test
    fun `contradiction requires explicit supersedes with reason`() {
        val existingFact = CanonicalFact(
            id = "fact-10",
            subject = "Espada Solar",
            predicate = "dono",
            objectValue = "Aldric",
            importance = 9,
            visibility = FactVisibility.PLAYER_KNOWN,
            knownBy = setOf("PLAYER"),
            originTurnIndex = 4,
        )

        val silentConflict = StructuredTurnPayload(
            facts = listOf(FactDeltaDto(subj = "Espada Solar", pred = "dono", obj = "Lorde Vane")),
        )
        val conflictReport = checker.validatePayloadInvariants(silentConflict, listOf(existingFact), emptyList())
        assertFalse(conflictReport.isValid)
        assertTrue(conflictReport.violations.any { it.code == "SILENT_CONTRADICTION" })

        val validSupersede = StructuredTurnPayload(
            facts = listOf(
                FactDeltaDto(
                    subj = "Espada Solar",
                    pred = "dono",
                    obj = "Lorde Vane",
                    supersedes = "fact-10",
                    supersedeReason = "Lorde Vane desarmou e roubou a espada no duelo",
                )
            ),
        )
        val validReport = checker.validatePayloadInvariants(validSupersede, listOf(existingFact), emptyList())
        assertTrue(validReport.isValid)
        assertEquals("Lorde Vane desarmou e roubou a espada no duelo", validReport.factsToSupersede["fact-10"])
    }

    @Test
    fun `dm only facts never leak to player journal and npcs only see known_by`() {
        val secretFact = CanonicalFact(
            id = "f-secret",
            subject = "Prefeito",
            predicate = "segredo",
            objectValue = "É um doppelganger",
            importance = 10,
            visibility = FactVisibility.DM_ONLY,
            knownBy = setOf("npc-cultista"),
            originTurnIndex = 1,
        )
        val publicFact = CanonicalFact(
            id = "f-pub",
            subject = "Ponte Velha",
            predicate = "estado",
            objectValue = "Desabada",
            importance = 7,
            visibility = FactVisibility.PLAYER_KNOWN,
            knownBy = setOf("ALL"),
            originTurnIndex = 2,
        )

        val playerJournal = checker.filterForPlayerJournal(listOf(secretFact, publicFact))
        assertEquals(listOf(publicFact), playerJournal)

        val guardKnowledge = checker.filterForSceneNpcKnowledge(listOf(secretFact, publicFact), setOf("npc-guarda"))
        assertEquals(listOf(publicFact), guardKnowledge)
    }
}
