package com.slayereditor.app.ui.editor

import com.slayereditor.app.ui.snap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PinchZoomTest {
    // A slow pinch: many events of +1.5% each (about ×2.1 in total).
    private val slowSteps = List(50) { 1.015f }

    @Test fun oldPerEventRoundingLostSlowPinch() {
        // What the editor did before: each step applied to the size already rounded.
        var size = 14f
        slowSteps.forEach { size = snap((size * it).coerceIn(8f, 32f), 1f) }
        assertEquals(14f, size)
    }

    @Test fun slowPinchGrowsTheFont() {
        val pinch = PinchZoom().apply { reset(14f) }
        var saved = 14f
        slowSteps.forEach { saved = snap(pinch.apply(it), 1f) }
        assertEquals(29f, saved)
    }

    @Test fun slowPinchShrinksTheFont() {
        val pinch = PinchZoom().apply { reset(14f) }
        var saved = 14f
        repeat(30) { saved = snap(pinch.apply(0.985f), 1f) }
        assertTrue(saved in 8f..9f)
    }

    @Test fun clampedToRange() {
        val pinch = PinchZoom().apply { reset(30f) }
        repeat(20) { pinch.apply(1.1f) }
        assertEquals(32f, pinch.size)
        repeat(40) { pinch.apply(0.9f) }
        assertEquals(8f, pinch.size)
    }

    @Test fun wheelNotchesChangeOnePointEach() {
        val wheel = WheelZoom().apply { sync(14f) }
        assertEquals(15f, wheel.add(1f))
        assertEquals(16f, wheel.add(1f))
        assertEquals(15f, wheel.add(-1f))
    }

    @Test fun trackpadFractionsAddUp() {
        val wheel = WheelZoom().apply { sync(14f) }
        assertEquals(null, wheel.add(0.4f))
        assertEquals(null, wheel.add(0.4f))
        assertEquals(15f, wheel.add(0.4f))
    }

    @Test fun reversingTheWheelReactsAtOnce() {
        val wheel = WheelZoom().apply { sync(14f) }
        wheel.add(0.9f) // almost a notch up, then down
        assertEquals(13f, wheel.add(-1f))
    }

    @Test fun wheelStaysInRange() {
        val wheel = WheelZoom().apply { sync(31f) }
        assertEquals(32f, wheel.add(3f))
        assertEquals(null, wheel.add(1f))
        wheel.sync(9f)
        assertEquals(8f, wheel.add(-5f))
    }

    @Test fun pinchingBackReturnsToTheStart() {
        val pinch = PinchZoom().apply { reset(14f) }
        repeat(20) { pinch.apply(1.02f) }
        repeat(20) { pinch.apply(1 / 1.02f) }
        assertEquals(14f, snap(pinch.size, 1f))
    }
}
