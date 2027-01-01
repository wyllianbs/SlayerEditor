package com.slayereditor.app.ui

/**
 * When to show Google Play's in-app review sheet: only after real use (a few runs over
 * several days) and rarely. Google applies its own quota on top, so a request may show
 * nothing; that is expected.
 */
object ReviewPolicy {
    const val MIN_RUNS = 5
    const val MIN_DAYS_SINCE_FIRST_USE = 3L
    const val MIN_DAYS_BETWEEN_ASKS = 120L
    private const val DAY_MS = 24L * 60 * 60 * 1000

    /**
     * [runs] counts every Run so far, [runsAtLastAsk] the count when the sheet was last
     * requested (0 if never); [lastAskMs] is 0 if never asked.
     */
    fun shouldAsk(runs: Int, firstUseMs: Long, lastAskMs: Long, runsAtLastAsk: Int, nowMs: Long): Boolean {
        if (runs - runsAtLastAsk < MIN_RUNS) return false
        if (nowMs - firstUseMs < MIN_DAYS_SINCE_FIRST_USE * DAY_MS) return false
        return lastAskMs == 0L || nowMs - lastAskMs >= MIN_DAYS_BETWEEN_ASKS * DAY_MS
    }
}
