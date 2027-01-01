package com.slayereditor.app.ui.toolbar

import org.junit.Assert.assertEquals
import org.junit.Test

class ToolbarLayoutTest {

    // Editor bar on a 411 dp phone: 407 dp usable, 9 buttons of 44 dp + 7 gaps of 2 dp.
    private val editorPerUnit = 44f * 9 + 2f * 7

    @Test fun autoSpacing_picksLargestPercentThatFits() {
        assertEquals(0.99f, autoSpacing(avail = 407f, fixed = 0f, perUnit = editorPerUnit), 1e-6f)
    }

    @Test fun autoSpacing_neverExceeds100Percent() {
        assertEquals(1f, autoSpacing(avail = 900f, fixed = 0f, perUnit = editorPerUnit), 1e-6f)
    }

    @Test fun autoSpacing_below90PercentFallsBackTo100() {
        // Needs ~0.8: too narrow to tap, so keep 100% and let the ⋮ menu take over.
        assertEquals(1f, autoSpacing(avail = 330f, fixed = 0f, perUnit = editorPerUnit), 1e-6f)
    }

    @Test fun autoSpacing_exactly90PercentIsAllowed() {
        assertEquals(0.9f, autoSpacing(avail = 0.9f * editorPerUnit, fixed = 0f, perUnit = editorPerUnit), 1e-6f)
    }

    @Test fun autoSpacing_fixedWidthReducesTheRoom() {
        // Spacer minimum and D-pad dot are fixed: they come off before scaling.
        assertEquals(0.95f, autoSpacing(avail = 100f, fixed = 5f, perUnit = 100f), 1e-6f)
    }

    @Test fun autoSpacing_invalidUnitIsSafe() {
        assertEquals(1f, autoSpacing(avail = 400f, fixed = 0f, perUnit = 0f), 1e-6f)
    }

    private val bar = listOf("files", "undo", "redo", "keyboard", "theme", "settings", "about")

    @Test fun collapse_nothingWhenEverythingFits() {
        assertEquals(emptySet<String>(), collapsedItems(bar, setOf("settings"), slots = 7))
        assertEquals(emptySet<String>(), collapsedItems(bar, setOf("settings"), slots = 10))
    }

    @Test fun collapse_markedItemsGoFirst() {
        assertEquals(setOf("settings", "about"), collapsedItems(bar, setOf("settings", "about"), slots = 5))
    }

    @Test fun collapse_thenTheLastRemainingOnes() {
        assertEquals(setOf("undo", "settings", "about"), collapsedItems(bar, setOf("undo"), slots = 4))
    }

    @Test fun collapse_onlyAsManyMarkedAsNeeded_inBarOrder() {
        assertEquals(setOf("undo"), collapsedItems(bar, setOf("theme", "undo"), slots = 6))
    }

    @Test fun collapse_zeroSlotsCollapsesEverything() {
        assertEquals(bar.toSet(), collapsedItems(bar, emptySet(), slots = 0))
    }
}
