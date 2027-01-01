package com.slayereditor.app.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewPolicyTest {
    private val day = 24L * 60 * 60 * 1000
    private val first = 1_000_000_000_000L

    @Test fun notBeforeEnoughRuns() =
        assertFalse(ReviewPolicy.shouldAsk(runs = 4, firstUseMs = first, lastAskMs = 0, runsAtLastAsk = 0, nowMs = first + 10 * day))

    @Test fun notBeforeEnoughDays() =
        assertFalse(ReviewPolicy.shouldAsk(runs = 20, firstUseMs = first, lastAskMs = 0, runsAtLastAsk = 0, nowMs = first + 2 * day))

    @Test fun asksAfterRunsAndDays() =
        assertTrue(ReviewPolicy.shouldAsk(runs = 5, firstUseMs = first, lastAskMs = 0, runsAtLastAsk = 0, nowMs = first + 3 * day))

    @Test fun notAgainTooSoon() =
        assertFalse(ReviewPolicy.shouldAsk(runs = 50, firstUseMs = first, lastAskMs = first + 3 * day, runsAtLastAsk = 5, nowMs = first + 60 * day))

    @Test fun againAfterIntervalAndNewRuns() =
        assertTrue(ReviewPolicy.shouldAsk(runs = 10, firstUseMs = first, lastAskMs = first + 3 * day, runsAtLastAsk = 5, nowMs = first + 124 * day))

    @Test fun notAgainWithoutNewRuns() =
        assertFalse(ReviewPolicy.shouldAsk(runs = 7, firstUseMs = first, lastAskMs = first + 3 * day, runsAtLastAsk = 5, nowMs = first + 200 * day))
}
