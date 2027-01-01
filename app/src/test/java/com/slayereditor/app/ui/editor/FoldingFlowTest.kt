package com.slayereditor.app.ui.editor

import com.slayereditor.app.data.Language
import com.slayereditor.app.testing.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What a tap on a fold marker goes through, end to end: the gutter finds the line of the
 * tapped row (as LineNumbers does), the editor toggles it (as CodeEditor.toggleFold does,
 * moving a caret that sat inside the block to its header) and the next update shows it
 * folded. CodeFoldingTest covers the detection and the folded view on their own.
 */
class FoldingFlowTest {
    private val code = """
        #include <stdio.h>

        int main(void) {
            int x = 1;
            if (x) {
                printf("x\n");
            }
            return 0;
        }
    """.trimIndent()

    /** The real line each row of [view] starts, or -1 (LineNumbers.lineOfRow on unwrapped rows). */
    private fun gutterLines(view: FoldView): List<Int> {
        val starts = CodeFolding.lineStarts(view.text)
        val shown = view.displayText()
        val rowStarts = listOf(0) + shown.indices.filter { shown[it] == '\n' }.map { it + 1 }
        return rowStarts.map { starts.binarySearch(view.toOriginal(it)).let { i -> if (i >= 0) i else -1 } }
    }

    /** CodeEditor.toggleFold: a caret inside the block goes to its header, then the block flips. */
    private fun toggle(state: FoldState, view: FoldView, header: Int, caret: Int): Int {
        val region = view.regions.single { it.headerLine == header }
        val newCaret = if (caret > region.hideStart && caret < region.hideEnd) region.hideStart else caret
        state.toggle(header)
        return newCaret
    }

    @Test
    fun aTapOnAMarkerFoldsTheBlockEvenWithTheCaretInsideIt() {
        val state = FoldState()
        val caret = code.indexOf("printf") // inside main and inside the if
        val before = state.update(code, Language.C, caret, caret, enabled = true)
        assertEquals("main and the if are foldable", listOf(2, 4), before.regions.map { it.headerLine })
        // The gutter shows a marker on main's row: the tap there names line 2.
        assertEquals(2, gutterLines(before)[2])
        val newCaret = toggle(state, before, 2, caret)
        val after = state.update(code, Language.C, newCaret, newCaret, enabled = true)
        assertEquals("main is folded", setOf(2), after.folded)
        assertTrue(after.displayText().contains("int main(void) {" + CodeFolding.PLACEHOLDER + "}"))
        // Folded, the rows still map to their real lines: main's marker stays tappable.
        assertEquals(listOf(0, 1, 2), gutterLines(after))
        // A second tap unfolds it.
        toggle(state, after, 2, newCaret)
        val again = state.update(code, Language.C, newCaret, newCaret, enabled = true)
        assertTrue(again.folded.isEmpty())
        assertEquals(code, again.displayText())
    }

    @Test
    fun anInnerBlockFoldsAndItsLinesLeaveTheGutter() {
        val state = FoldState()
        val view = state.update(code, Language.C, 0, 0, enabled = true)
        toggle(state, view, 4, 0)
        val folded = state.update(code, Language.C, 0, 0, enabled = true)
        assertEquals(setOf(4), folded.folded)
        val lines = gutterLines(folded)
        assertTrue("line 4 shows", 4 in lines)
        assertFalse("its body is hidden", 5 in lines || 6 in lines)
        assertEquals("the lines after it are numbered as before", listOf(0, 1, 2, 3, 4, 7, 8), lines)
    }

    @Test
    fun tapsInTheGutterColumnReachTheFoldToggle() {
        // In the editor's vertical scroll the gutter's canvas has no height of its own: it
        // drew its numbers, but no tap ever reached a pointer handler on it (folding was dead
        // after the gutter became a canvas). Forcing a height on it shifted the numbers. The
        // editor's row, as tall as the text, takes the taps in the gutter's column instead.
        val gutter = Sources.stripComments(Sources.kt("ui/editor/LineNumbers.kt"))
        assertFalse("the gutter must not rely on its own pointer input", "pointerInput" in gutter || "heightIn" in gutter)
        assertTrue("the row of a tap is found with the gutter's own mapping", "internal fun gutterLineAt(" in gutter)
        val editor = Sources.stripComments(Sources.kt("ui/editor/CodeEditor.kt"))
        val row = editor.substringAfter(".verticalScroll(verticalScroll)").substringBefore("if (showLineNumbers")
        assertTrue("the editor's row takes the gutter taps",
            Regex("""detectTapGestures \{ pos -> if \(pos\.x < gutterWidthPx\) currentGutterTap\(pos\.y\) \}""").containsMatchIn(row))
        assertTrue("the tap toggles through gutterLineAt", Regex("""gutterLineAt\([\s\S]{0,200}toggleFold\(line\)""").containsMatchIn(editor))
        assertTrue("the gutter's width is measured", ".onSizeChanged { gutterWidthPx = it.width }" in editor)
    }
}
