package com.slayereditor.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolbarOrderTest {

    @Test fun savedOrderIsKept() {
        val saved = ToolbarItem.DEFAULT.reversed()
        assertEquals(saved, ToolbarItem.fromNames(saved.map { it.name }))
    }

    @Test fun emptyOrUnknownFallsBackToDefault() {
        assertEquals(ToolbarItem.DEFAULT, ToolbarItem.fromNames(emptyList()))
        assertEquals(ToolbarItem.DEFAULT, ToolbarItem.fromNames(listOf("NOT_A_BUTTON")))
    }

    @Test fun unknownNamesAreDropped() {
        val names = ToolbarItem.DEFAULT.map { it.name }.toMutableList().apply { add(2, "REMOVED_IN_UPDATE") }
        assertEquals(ToolbarItem.DEFAULT, ToolbarItem.fromNames(names))
    }

    @Test fun itemAddedInAnUpdateIsInsertedNearItsDefaultPlace() {
        // A saved order from before THEME existed, with the user's own order kept.
        val saved = listOf("RUN", "INTERACTIVE", "FILES", "UNDO", "REDO", "KEYBOARD_LOCK", "SETTINGS", "ABOUT")
        val merged = ToolbarItem.fromNames(saved)
        assertEquals(ToolbarItem.DEFAULT.size, merged.size)
        assertEquals(ToolbarItem.KEYBOARD_LOCK, merged[merged.indexOf(ToolbarItem.THEME) - 1])
    }

    @Test fun consoleOrderMergesTheSameWay() {
        val saved = listOf(ConsoleItem.COPY, ConsoleItem.ESC, ConsoleItem.TAB)
        val merged = ConsoleItem.fromNames(saved.map { it.name })
        assertEquals(saved, merged.filter { it in saved }) // the user's relative order survives
        assertEquals(ConsoleItem.entries.toSet(), merged.toSet())
        assertEquals(ConsoleItem.entries.size, merged.size)
    }

    @Test fun overflowAbsentVersusEmpty() {
        // Absent key -> caller uses the default; an empty saved set is a real choice.
        assertNull(ConsoleItem.overflowFromNames(null))
        assertEquals(emptySet<ConsoleItem>(), ConsoleItem.overflowFromNames(emptyList()))
        assertEquals(setOf(ConsoleItem.PASTE), ConsoleItem.overflowFromNames(listOf("PASTE", "GONE")))
    }
}
