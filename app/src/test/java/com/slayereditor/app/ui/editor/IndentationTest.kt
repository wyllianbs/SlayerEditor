package com.slayereditor.app.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IndentationTest {
    @Test fun makefileRoundTripKeepsTabs() {
        val original = "all: main\n\tgcc -o main main.c\n\t\t@echo done\n"
        val shown = Indentation.expandLeadingTabs(original, 4)
        assertFalse(shown.contains('\t'))
        assertEquals(original, Indentation.retabLeading(shown, 4))
    }

    @Test fun alignmentRemainderStaysSpaces() =
        assertEquals("\t  x = 1\n", Indentation.retabLeading("      x = 1\n", 4))

    @Test fun onlyLeadingIndentationChanges() =
        assertEquals("\tprint(\"a    b\")\n", Indentation.retabLeading("    print(\"a    b\")\n", 4))

    @Test fun blankLinesAndNoNewlineAtEnd() =
        assertEquals("a\n    \n\tb", Indentation.retabLeading("a\n    \n    b", 4))

    @Test fun crlfLines() =
        assertEquals("x\r\n\ty\r\n", Indentation.retabLeading("x\r\n    y\r\n", 4))

    @Test fun detectsTabs() {
        val d = Indentation.detect("int main() {\n\treturn 0;\n}\n")
        assertTrue(d!!.useTabs)
    }

    @Test fun detectsSpaceWidth() {
        val d = Indentation.detect("def f():\n  return 1\n")
        assertFalse(d!!.useTabs)
        assertEquals(2, d.width)
    }

    @Test fun makefileAlwaysTabs() {
        assertTrue(Indentation.detect("CC=gcc\n", "Makefile")!!.useTabs)
        assertTrue(Indentation.isMakefile("/root/p/rules.mk"))
    }

    @Test fun nothingIndented() = assertNull(Indentation.detect("a\nb\n"))
}
