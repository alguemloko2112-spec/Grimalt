package com.example.domain

import com.example.domain.dice.AdvantageMode
import com.example.domain.dice.DiceEngine
import com.example.domain.dice.DiceParseException
import com.example.domain.dice.RandomSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiceEngineTest {

    @Test
    fun `secure random d20 distribution covers all faces evenly`() {
        val engine = DiceEngine()
        val counts = IntArray(21)
        val samples = 10_000
        repeat(samples) {
            val roll = engine.roll("1d20")
            assertTrue(roll.total in 1..20)
            counts[roll.total]++
        }
        val expectedPerFace = samples / 20.0
        for (face in 1..20) {
            assertTrue(
                "Face $face count ${counts[face]} deviated too far from $expectedPerFace",
                counts[face] in 350..650,
            )
        }
    }

    @Test
    fun `supports compound expressions keep highest lowest drop lowest and advantage`() {
        val sequence = listOf(3, 17, 1, 5, 5, 2, 0, 5, 3, 1).iterator()
        val fakeRandom = RandomSource { bound -> (sequence.next() % bound) }
        val engine = DiceEngine(fakeRandom)

        val adv = engine.roll("1d20+3", AdvantageMode.ADVANTAGE)
        assertEquals(21, adv.total)
        assertEquals(2, adv.outcomes.size)

        val kh = engine.roll("4d6kh3")
        assertEquals(15, kh.total)
        assertEquals(3, kh.outcomes.count { it.kept })

        val dl = engine.roll("3d6dl1")
        assertEquals(10, dl.total)
        assertFalse(dl.outcomes.first { it.value == 1 }.kept)
    }

    @Test
    fun `exploding dice add extra rolls on max face`() {
        val sequence = listOf(5, 5, 2, 1).iterator()
        val engine = DiceEngine { sequence.next() }
        val res = engine.roll("1d6!")
        assertEquals(15, res.total)
        assertEquals(3, res.outcomes.size)
        assertTrue(res.outcomes[1].explodedFrom)
    }

    @Test(expected = DiceParseException::class)
    fun `invalid notation throws DiceParseException`() {
        DiceEngine().roll("2d20abc")
    }
}
