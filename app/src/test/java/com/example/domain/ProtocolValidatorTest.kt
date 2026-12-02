package com.example.domain

import com.example.domain.protocol.PROTOCOL_DELIMITER
import com.example.domain.protocol.ProtocolValidationResult
import com.example.domain.protocol.ProtocolValidator
import com.example.domain.protocol.ReasoningStripper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProtocolValidatorTest {

    private val validator = ProtocolValidator()

    @Test
    fun `strips thinking blocks and parses valid delimited payload`() {
        val raw = """
            <think>Vou decidir pedir furtividade porque há guardas.</think>
            Você se esgueira pelas sombras da viela molhada enquanto duas tochas vacilam no portão.
            $PROTOCOL_DELIMITER
            ```json
            {
              "rolls": [
                { "id": "r1", "kind": "CHECK", "stat": "DES", "skill": "furtividade", "dc": 13, "adv": "NORMAL", "why": "Passar sem ser visto pelos guardas" }
              ],
              "state": { "hp": [], "items": [], "location": "Viela do Porto", "time_advance_min": 5, "conditions": [] },
              "facts": [
                { "subj": "Portão Sul", "pred": "vigilancia", "obj": "Dois guardas armados", "vis": "PLAYER_KNOWN", "importance": 6, "known_by": ["PLAYER"] }
              ],
              "npcs": [],
              "clocks": [],
              "suggestions": ["Deslizar atrás das carroças", "Distrair com uma pedra", "Recuar para a taverna"],
              "scene": { "end": false }
            }
            ```
        """.trimIndent()

        val cleaned = ReasoningStripper.strip(raw)
        assertFalse(cleaned.contains("<think>"))

        val result = validator.parseAndValidate(raw)
        assertTrue(result is ProtocolValidationResult.Valid)
        val valid = result as ProtocolValidationResult.Valid
        assertEquals(1, valid.response.payload.rolls.size)
        assertEquals(3, valid.response.payload.suggestions.size)
        assertEquals("Viela do Porto", valid.response.payload.state.location)
    }

    @Test
    fun `invalid schema triggers repair errors`() {
        val broken = """
            O portão range diante de você.
            $PROTOCOL_DELIMITER
            {
              "rolls": [{ "id": "r1", "kind": "INVENTED", "why": "" }],
              "facts": [{ "subj": "Rei", "pred": "estado", "obj": "vivo", "vis": "SECRET", "importance": 15, "supersedes": "f-1" }]
            }
        """.trimIndent()

        val result = validator.parseAndValidate(broken)
        assertTrue(result is ProtocolValidationResult.Invalid)
        val invalid = result as ProtocolValidationResult.Invalid
        assertTrue(invalid.errors.size >= 4)
        val repairPrompt = validator.buildRepairPrompt(invalid)
        assertTrue(repairPrompt.contains(PROTOCOL_DELIMITER))
    }
}
