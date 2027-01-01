package com.slayereditor.app.ui.editor

import com.slayereditor.app.data.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EditingTest {
    @Test fun leadingTabsOnlyAreExpandedAndRestored() {
        val original = "\tx = \"a\tb\"\n\t\tcol1\tcol2\n"
        val shown = Indentation.expandLeadingTabs(original, 4)
        assertEquals("    x = \"a\tb\"\n        col1\tcol2\n", shown)
        assertEquals(original, Indentation.retabLeading(shown, 4))
    }

    @Test fun typedTabBecomesSpacesButPastedCodeKeepsInnerTabs() {
        val typed = Indentation.expandInsertedTabs("ab\tc", 2, 3, 3, 4)
        assertEquals("ab    c", typed.text)
        assertEquals(6, typed.caret)
        // Pasted at a line start: the indent tab becomes spaces, the tab in the string stays.
        val text = "x\n\tprint(\"a\tb\")\ny"
        val pasted = Indentation.expandInsertedTabs(text, 2, 16, 16, 4)
        assertEquals("x\n    print(\"a\tb\")\ny", pasted.text)
        assertEquals(19, pasted.caret)
    }

    @Test fun insertedRange() {
        assertEquals(2 to 3, EditOps.insertedRange("abcd", "abXcd"))
        assertEquals(1 to 1, EditOps.insertedRange("abc", "ac"))
        assertEquals(3 to 5, EditOps.insertedRange("aaa", "aaaaa"))
    }

    @Test fun closingBracketStepsOverTheAutoInsertedOne() {
        // "foo(|)" + ")" typed at the caret
        assertEquals("foo()", EditOps.stepOverCloser("foo()", "foo())", 5))
        // No closer after the caret: a normal insert.
        assertNull(EditOps.stepOverCloser("foo(", "foo()", 5))
        assertNull(EditOps.stepOverCloser("a]", "a)]", 2))
    }

    @Test fun backspaceInEmptyPairRemovesBoth() {
        // "f(|)" -> Backspace deletes "(" at 1
        assertEquals("f", EditOps.deleteEmptyPair("f()", "f)", 1))
        assertEquals("", EditOps.deleteEmptyPair("\"\"", "\"", 0))
        assertNull(EditOps.deleteEmptyPair("f(x)", "fx)", 1))
    }

    @Test fun deadKeysComposeAccents() {
        val keys = DeadKeys()
        val tilde = DeadKeys.COMBINING_ACCENT or 0x0303
        val acute = DeadKeys.COMBINING_ACCENT or 0x0301
        assertNull(keys.feed(tilde))
        assertEquals("ã", keys.feed('a'.code))
        assertNull(keys.feed(acute))
        assertEquals("É", keys.feed('E'.code))
        assertNull(keys.feed(tilde))
        assertEquals("~", keys.feed(' '.code))
        assertNull(keys.feed(acute))
        assertEquals("´x", keys.feed('x'.code))
        assertEquals("ç", keys.feed('ç'.code))
    }

    @Test fun undoGroupsTypingAndRestoresTheCaret() {
        var now = 0L
        val h = UndoHistory(clock = { now })
        var text = ""
        for (c in "hello") { h.record(UndoHistory.Entry(text, text.length, text.length), text + c); text += c; now += 100 }
        h.record(UndoHistory.Entry(text, 5, 5), "$text "); text += " "; now += 100
        for (c in "world") { h.record(UndoHistory.Entry(text, text.length, text.length), text + c); text += c; now += 100 }
        val back1 = h.undo(UndoHistory.Entry(text, text.length, text.length))!!
        assertEquals("hello ", back1.text)
        assertEquals(6, back1.selStart)
        val back2 = h.undo(UndoHistory.Entry(back1.text, 6, 6))!!
        assertEquals("hello", back2.text)
        val back3 = h.undo(UndoHistory.Entry(back2.text, 5, 5))!!
        assertEquals("", back3.text)
        assertNull(h.undo(back3))
        assertEquals("hello", h.redo(back3)!!.text)
    }

    @Test fun undoKeepsMemoryBounded() {
        val h = UndoHistory(maxChars = 1_000)
        var text = "x".repeat(400)
        repeat(10) { h.record(UndoHistory.Entry(text, 0, 0), "$text\n"); text += "\n" }
        var steps = 0
        var cur = UndoHistory.Entry(text, 0, 0)
        while (true) { cur = h.undo(cur) ?: break; steps++ }
        assertEquals(2, steps)
    }

    @Test fun unknownExtensionsAreNotC() {
        assertNull(Language.fromExtension("md"))
        assertEquals(Language.JAVASCRIPT, Language.fromExtension("ts"))
        assertEquals(Language.TEXT, Language.fromExtension("txt"))
    }
}
