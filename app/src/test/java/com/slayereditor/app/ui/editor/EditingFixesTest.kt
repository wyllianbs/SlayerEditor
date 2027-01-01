package com.slayereditor.app.ui.editor

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Editing helpers added in 4.0.4: word jumps, block indent, the locked fields' keys. */
class EditingFixesTest {
    @Test
    fun ctrlArrowsJumpWords() {
        val t = "int  main(void) {\n  return x_1;\n}"
        assertEquals(5, EditOps.wordLeft(t, 9))   // from "main|(" to "|main"
        assertEquals(0, EditOps.wordLeft(t, 5))   // spaces skipped, then "int"
        assertEquals(3, EditOps.wordRight(t, 0))  // "int|"
        assertEquals(9, EditOps.wordRight(t, 3))  // spaces skipped, then "main|"
        val nl = t.indexOf('\n')
        assertEquals(nl + 1, EditOps.wordRight(t, nl)) // a line break is one step
        assertEquals(nl, EditOps.wordLeft(t, nl + 1))
        assertEquals(t.indexOf("x_1") + 3, EditOps.wordRight(t, t.indexOf("x_1")))
    }

    @Test
    fun tabIndentsAndShiftTabOutdentsTheSelectedLines() {
        val t = "a\nb\nc\n"
        val r = EditOps.indentLines(t, 0, 3, "    ", outdent = false) // "a\nb" selected
        assertEquals("    a\n    b\nc\n", r.text)
        assertEquals("    a\n    b", r.text.substring(r.start, r.end).let { "    " + it })
        val back = EditOps.indentLines(r.text, r.start, r.end, "    ", outdent = true)
        assertEquals(t, back.text)
        // A tab, or fewer spaces than the unit, are removed too.
        assertEquals("x\ny\n", EditOps.indentLines("\tx\n  y\n", 0, 7, "    ", outdent = true).text)
        // A selection ending at a line start leaves that line alone.
        assertEquals("  a\nb", EditOps.indentLines("a\nb", 0, 2, "  ", outdent = false).text)
    }

    private fun key(v: TextFieldValue, k: Key, ctrl: Boolean = false, shift: Boolean = false, char: Int = 0, single: Boolean = true) =
        LockedKeys.handle(v, k, ctrl, shift, single, char, DeadKeys(), clipboard = { "clip\nboard" }, copy = {})

    @Test
    fun lockedFieldsEditWithAPhysicalKeyboard() {
        val v = TextFieldValue("abc", TextRange(1))
        assertEquals("axbc", key(v, Key.X, char = 'x'.code)!!.text)
        assertEquals("bc", key(v, Key.Backspace)!!.text)
        assertEquals("ac", key(v, Key.Delete)!!.text)
        assertEquals(TextRange(0, 3), key(v, Key.A, ctrl = true)!!.selection)
        assertEquals("aclip boardbc", key(v, Key.V, ctrl = true)!!.text) // single line: no line break
        assertEquals(TextRange(3), key(v, Key.MoveEnd)!!.selection)
        assertEquals(TextRange(1, 2), key(v, Key.DirectionRight, shift = true)!!.selection)
        assertNull("Tab moves the focus on", key(v, Key.Tab))
        assertNull("Enter submits a one-line field", key(v, Key.Enter))
        assertEquals("a\nbc", key(v, Key.Enter, single = false)!!.text)
        val selected = TextFieldValue("abcd", TextRange(1, 3))
        assertEquals(TextRange(1), key(selected, Key.DirectionLeft)!!.selection)
        assertEquals(TextRange(3), key(selected, Key.DirectionRight)!!.selection)
        assertEquals("ad", key(selected, Key.X, ctrl = true)!!.text)
    }

    @Test
    fun deadKeysComposeInLockedFields() {
        val dead = DeadKeys()
        val v = TextFieldValue("", TextRange(0))
        val accent = DeadKeys.COMBINING_ACCENT or 0x0303
        val r1 = LockedKeys.handle(v, Key.Unknown, false, false, true, accent, dead, { null }, {})!!
        val r2 = LockedKeys.handle(r1, Key.A, false, false, true, 'a'.code, dead, { null }, {})!!
        assertEquals("ã", r2.text)
    }
}
