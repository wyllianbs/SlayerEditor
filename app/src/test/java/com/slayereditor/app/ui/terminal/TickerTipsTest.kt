package com.slayereditor.app.ui.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TickerTipsTest {

    @Test fun everyTipOncePerRound() {
        repeat(200) { seed ->
            val round = shuffledRound(5, previousLast = null, random = Random(seed))
            assertEquals((0 until 5).toList(), round.sorted())
        }
    }

    @Test fun roundNeverStartsWithThePreviousLastTip() {
        repeat(500) { seed ->
            val previous = seed % 5
            val round = shuffledRound(5, previousLast = previous, random = Random(seed))
            assertNotEquals(previous, round.first())
            assertEquals((0 until 5).toList(), round.sorted())
        }
    }

    @Test fun orderActuallyVaries() {
        val firsts = (0 until 100).map { shuffledRound(5, null, Random(it)).first() }.toSet()
        assertTrue(firsts.size > 1)
    }

    @Test fun singleTipIsSafe() {
        assertEquals(listOf(0), shuffledRound(1, previousLast = 0))
    }
}
