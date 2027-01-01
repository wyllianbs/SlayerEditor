package com.slayereditor.app.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Test

class EditOpsTest {

    @Test fun selectionIsUsedWhenPresent() {
        assertEquals(2 to 5, EditOps.target("abcdefg", 2, 5))
    }

    @Test fun selectionIsOrderedRegardlessOfDirection() {
        assertEquals(2 to 5, EditOps.target("abcdefg", 5, 2))
    }

    @Test fun collapsedCaretTakesTheWholeLineWithNewline() {
        val t = "line1\nline2\nline3"
        // caret inside "line2"
        val caret = t.indexOf("line2") + 2
        assertEquals((t.indexOf("line2")) to (t.indexOf("line2") + "line2".length + 1), EditOps.target(t, caret, caret))
    }

    @Test fun lastLineWithoutNewlineEndsAtTextEnd() {
        val t = "a\nb"
        assertEquals(2 to 3, EditOps.target(t, 3, 3))
    }

    @Test fun caretAtLineStartAndEndStillTakesTheLine() {
        val t = "ab\ncd\n"
        // start of "cd"
        assertEquals(3 to 6, EditOps.target(t, 3, 3))
        // end of "cd" (before its newline)
        assertEquals(3 to 6, EditOps.target(t, 5, 5))
    }

    @Test fun emptyText() {
        assertEquals(0 to 0, EditOps.target("", 0, 0))
    }

    @Test fun firstLine() {
        val t = "first\nsecond"
        assertEquals(0 to 6, EditOps.target(t, 2, 2))
    }

    // Typed quote at the end of the text: the caret is right after it.
    private fun closes(textWithQuote: String, lang: com.slayereditor.app.data.Language) =
        EditOps.autoClosesSingleQuote(textWithQuote, textWithQuote.length - 1, lang)

    @Test fun apostropheInAWordDoesNotClose() =
        org.junit.Assert.assertFalse(closes("// don'", com.slayereditor.app.data.Language.C))

    @Test fun quoteAfterSpaceOrParenCloses() {
        org.junit.Assert.assertTrue(closes("x = '", com.slayereditor.app.data.Language.PYTHON))
        org.junit.Assert.assertTrue(closes("f('", com.slayereditor.app.data.Language.JAVASCRIPT))
    }

    @Test fun pythonStringPrefixesClose() {
        org.junit.Assert.assertTrue(closes("x = f'", com.slayereditor.app.data.Language.PYTHON))
        org.junit.Assert.assertTrue(closes("x = rb'", com.slayereditor.app.data.Language.PYTHON))
        org.junit.Assert.assertFalse(closes("# it'", com.slayereditor.app.data.Language.PYTHON))
    }

    @Test fun rustNeverClosesSingleQuote() =
        org.junit.Assert.assertFalse(closes("fn f<'", com.slayereditor.app.data.Language.RUST))
}

