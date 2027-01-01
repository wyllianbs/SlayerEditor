package com.slayereditor.app.testing

import org.junit.Assert.assertTrue

/**
 * Timing for the performance tests. Budgets are wall-clock milliseconds on a desktop
 * JVM, a few times above today's numbers, so a real regression (an accidental O(n²),
 * a catastrophic regex) fails and a busy machine does not. Phones are several times
 * slower, which is why per-keystroke work has tight budgets. A slower build machine
 * can scale every budget with the environment variable SLAYER_PERF_FACTOR (e.g. 3).
 */
object Perf {
    val factor: Double = System.getenv("SLAYER_PERF_FACTOR")?.toDoubleOrNull()?.coerceAtLeast(0.1) ?: 1.0

    /** Median wall time of [runs] timed runs of [block], after [warmup] untimed ones (JIT). */
    fun medianMs(warmup: Int = 3, runs: Int = 7, block: () -> Unit): Double {
        repeat(warmup) { block() }
        val times = List(runs) {
            val t0 = System.nanoTime()
            block()
            (System.nanoTime() - t0) / 1e6
        }.sorted()
        return times[times.size / 2]
    }

    fun assertWithin(budgetMs: Double, what: String, warmup: Int = 3, runs: Int = 7, block: () -> Unit) {
        val limit = budgetMs * factor
        var ms = medianMs(warmup, runs, block)
        // A busy machine (lint running beside the tests, an emulator) slows a measurement
        // down now and then; a real regression is slow every time. Over the budget, it is
        // measured again, up to three times in all, and the best median counts.
        var attempts = 1
        while (ms > limit && attempts < 3) {
            System.gc()
            Thread.sleep(300)
            ms = minOf(ms, medianMs(1, runs, block))
            attempts++
        }
        println("PERF %-60s %9.3f ms (budget %.1f ms)".format(what, ms, limit))
        assertTrue("$what took %.3f ms, budget %.1f ms".format(ms, limit), ms <= limit)
    }
}
