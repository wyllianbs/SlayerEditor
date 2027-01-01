package com.slayereditor.app.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.roundToInt

class SliderSnapTest {

    @Test fun floatErrorIsRemoved() {
        // 0.98 from a slider arrives as 0.97999…; it must show 98%, not 97%.
        val raw = 0.97999996f
        assertEquals(98, (snap(raw, 0.01f) * 100).roundToInt())
        assertEquals(0.98f, snap(raw, 0.01f), 1e-6f)
    }

    @Test fun everyPercentStepIsReachable() {
        val shown = (40..150).map { p -> (snap(p / 100f - 1e-6f, 0.01f) * 100).roundToInt() }
        assertEquals((40..150).toList(), shown)
    }

    @Test fun wholeUnitSteps() {
        assertEquals(3f, snap(2.9999f, 1f), 0f)
        assertEquals(12f, snap(12.4f, 1f), 0f)
    }
}
