package com.example.domain

import com.example.domain.dice.DiceEngine
import com.example.domain.random.OracleLikelihood
import com.example.domain.random.RandomTableCategory
import com.example.domain.random.RandomTablesAndOracle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RandomTablesAndOracleTest {

    @Test
    fun `oracle respects likelihood thresholds`() {
        val lowRoll = RandomTablesAndOracle(DiceEngine { 0 })
        val highRoll = RandomTablesAndOracle(DiceEngine { 99 })

        val likelyYes = lowRoll.consultOracle("O guarda está distraído?", OracleLikelihood.PROVAVEL)
        assertEquals(1, likelyYes.roll100)
        assertTrue(likelyYes.answer.name.startsWith("SIM"))

        val unlikelyNo = highRoll.consultOracle("Há um tesouro escondido?", OracleLikelihood.IMPROVAVEL)
        assertEquals(100, unlikelyNo.roll100)
        assertTrue(unlikelyNo.answer.name.startsWith("NAO"))
    }

    @Test
    fun `random table draw avoids recently used entries until exhausted`() {
        val tables = RandomTablesAndOracle(DiceEngine { 0 })
        val pool = listOf("Aldo", "Breno", "Caio")
        val first = tables.drawAvoidingRepeats(RandomTableCategory.NAME_POOL, "Imperial", pool, emptyList())
        assertEquals("Aldo", first.entry)

        val second = tables.drawAvoidingRepeats(RandomTableCategory.NAME_POOL, "Imperial", pool, first.updatedRecentlyUsed)
        assertFalse(second.entry == "Aldo")
        assertEquals("Breno", second.entry)
    }
}
