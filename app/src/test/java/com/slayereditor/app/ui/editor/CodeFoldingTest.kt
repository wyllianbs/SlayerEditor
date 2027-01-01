package com.slayereditor.app.ui.editor

import com.slayereditor.app.data.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CodeFoldingTest {

    private fun headers(text: String, lang: Language) = CodeFolding.detect(text, lang).map { it.headerLine }
    private fun region(text: String, lang: Language, header: Int) =
        CodeFolding.detect(text, lang).first { it.headerLine == header }
    private fun fold(text: String, lang: Language, vararg lines: Int) =
        FoldView.build(text, CodeFolding.detect(text, lang), lines.toSet())

    private val cMain = """
        #include <stdio.h>

        int main(void) {
            if (1) {
                printf("x\n");
            }
            return 0;
        }
    """.trimIndent()

    // ── Detection: braces ──

    @Test fun everyLanguageFolds() {
        for (lang in Language.entries) assertTrue(lang.name, CodeFolding.supports(lang))
    }

    // ── Indentation (text, scripts, custom languages without braces) ──

    @Test fun plainTextFoldsByIndentation() {
        val yaml = "app:\n  name: x\n  deps:\n    - a\n\n    - b\nother: 1\n"
        assertEquals(listOf(0, 2), headers(yaml, Language.TEXT))
        val v = fold(yaml, Language.TEXT, 0)
        assertEquals("app:" + CodeFolding.PLACEHOLDER + "\nother: 1\n", v.displayText())
    }

    @Test fun aShellScriptFoldsItsBlocks() {
        val sh = "if [ -f x ]; then\n\techo yes\n\tls\nfi\nfor f in *; do\n    echo \"${'$'}f\"\ndone\n"
        assertEquals(listOf(0, 4), headers(sh, Language.TEXT))
    }

    @Test fun aCustomLanguageWithoutBracesFoldsByIndentation() {
        // Ruby opens as a custom language shown like C: no braces, so its indentation counts.
        val rb = "class Dog\n  def bark\n    puts 'woof'\n  end\nend\n"
        assertEquals(listOf(0, 1), headers(rb, Language.C))
        // With braces, only the braces count (an indented continuation line is no block).
        val c = "int f(void) {\n    return g(1,\n             2);\n}\n"
        assertEquals(listOf(0), headers(c, Language.C))
    }

    // ── Go and Rust ──

    @Test fun goFunctionsBlocksAndRawStrings() {
        val go = "package main\n\nimport \"fmt\"\n\nfunc main() {\n\tpath := `C:\\dir\\` // raw: no escapes\n\tbraces := \"}\"\n\tr := '{'\n\tif true {\n\t\tfmt.Println(path, braces, r)\n\t}\n}\n"
        assertEquals(listOf(4, 8), headers(go, Language.GO))
        val v = fold(go, Language.GO, 4)
        assertEquals("package main\n\nimport \"fmt\"\n\nfunc main() {" + CodeFolding.PLACEHOLDER + "}\n", v.displayText())
    }

    @Test fun goMultiLineImportAndStructFold() {
        val go = "import (\n\t\"fmt\"\n\t\"os\"\n)\n\ntype P struct {\n\tX int\n\tY int\n}\n"
        assertEquals("the struct folds (parentheses never do)", listOf(5), headers(go, Language.GO))
    }

    @Test fun rustLifetimesAreNotChars() {
        // An odd number of lifetimes on a line used to open a "char" up to the line end,
        // hiding that line's '{'.
        val rs = "fn longest<'a>(x: &'a str, y: &str) -> &'a str {\n    let c = '{';\n    let e = '\\'';\n    if x.len() > 1 {\n        x\n    } else {\n        y\n    }\n}\n"
        assertEquals(listOf(0, 3, 5), headers(rs, Language.RUST))
        val inner = "fn f(s: &'static str) {\n    'outer: loop {\n        break 'outer;\n    }\n}\n"
        assertEquals(listOf(0, 1), headers(inner, Language.RUST))
    }

    @Test fun cFunctionAndNestedBlock() {
        assertEquals(listOf(2, 3), headers(cMain, Language.C))
        val main = region(cMain, Language.C, 2)
        assertEquals(7, main.lastLine)
        assertEquals(cMain.indexOf('\n', cMain.indexOf("int main")), main.hideStart)
        assertEquals(cMain.lastIndexOf('}'), main.hideEnd)
        assertEquals(5, region(cMain, Language.C, 3).lastLine)
    }

    @Test fun oneLineBlocksAreNotFoldable() {
        assertEquals(emptyList<Int>(), headers("int f() { return 1; }\nint g() {}\n", Language.C))
    }

    @Test fun bracesInStringsCommentsAndCharsAreIgnored() {
        val src = """
            int f() {
                char *s = "{ not a block";
                char c = '{';
                // { comment
                /* {
                   } */
                return 0;
            }
        """.trimIndent()
        val r = CodeFolding.detect(src, Language.C)
        assertEquals(listOf(0), r.map { it.headerLine })
        assertEquals(7, r[0].lastLine)
    }

    @Test fun escapedQuoteInsideStringDoesNotEndIt() {
        val src = "void f() {\n    puts(\"a \\\" { b\");\n}\n"
        assertEquals(listOf(0), headers(src, Language.C))
    }

    @Test fun cppClassAndNamespace() {
        val src = """
            namespace app {
            class A {
            public:
                void f() {
                    x++;
                }
            };
            }
        """.trimIndent()
        assertEquals(listOf(0, 1, 3), headers(src, Language.CPP))
        assertEquals(6, region(src, Language.CPP, 1).lastLine)
    }

    @Test fun jsElseChainAndTemplateLiteral() {
        val src = """
            if (a) {
                x = `{ ${'$'}{y} }`;
            } else {
                z();
            }
        """.trimIndent()
        val r = CodeFolding.detect(src, Language.JAVASCRIPT)
        assertEquals(listOf(0, 2), r.map { it.headerLine })
        assertEquals(2, r[0].lastLine)
        assertEquals(4, r[1].lastLine)
    }

    @Test fun twoBlocksOpeningOnOneLineKeepTheOuter() {
        val src = "foo(function () { bar(() => {\n    x();\n}); });\n"
        // Inner closes on line 2; outer closes on line 2 as well but later: only one header, the outer.
        val r = CodeFolding.detect(src, Language.JAVASCRIPT)
        assertEquals(1, r.size)
        assertEquals(src.lastIndexOf('}'), r[0].hideEnd)
    }

    @Test fun unbalancedBracesDoNotCrash() {
        assertEquals(emptyList<Int>(), headers("}\n}\nint x;\n", Language.C))
        assertEquals(emptyList<Int>(), headers("int f() {\n  x;\n", Language.C))
    }

    // ── Detection: Python ──

    private val py = """
        import sys

        def main():
            x = 1

            if x:
                print(x)
            # trailing comment
        # top comment

        class A:
            pass
    """.trimIndent()

    @Test fun pythonBlocksByIndentation() {
        assertEquals(listOf(2, 5, 10), headers(py, Language.PYTHON))
        val main = region(py, Language.PYTHON, 2)
        assertEquals(6, main.lastLine) // blank line inside, trailing comments not included
        assertEquals(6, region(py, Language.PYTHON, 5).lastLine)
        assertEquals(11, region(py, Language.PYTHON, 10).lastLine)
        val lines = py.split('\n')
        assertEquals(py.indexOf(lines[2]) + lines[2].length, main.hideStart)
        assertEquals(py.indexOf(lines[6]) + lines[6].length, main.hideEnd)
    }

    @Test fun pythonHeaderWithoutBodyIsNotFoldable() {
        assertEquals(emptyList<Int>(), headers("def f():\n", Language.PYTHON))
        assertEquals(emptyList<Int>(), headers("def f(): return 1\nx = 2\n", Language.PYTHON))
    }

    @Test fun pythonDocstringAtColumnZeroStaysInsideTheBlock() {
        val src = "def f():\n    \"\"\"Doc\nnot indented:\n    \"\"\"\n    return 1\nx = 2\n"
        val r = CodeFolding.detect(src, Language.PYTHON)
        assertEquals(listOf(0), r.map { it.headerLine })
        assertEquals(4, r[0].lastLine)
    }

    @Test fun pythonColonInsideBracketsOrStringsIsNotAHeader() {
        val src = "d = {\n    'a':\n        1,\n}\ns = 'x:'\nt = x[1:\n]\n"
        assertEquals(emptyList<Int>(), headers(src, Language.PYTHON))
    }

    @Test fun pythonCommentAfterColonStillAHeader() {
        val src = "for i in range(3):  # loop\n    print(i)\n"
        assertEquals(listOf(0), headers(src, Language.PYTHON))
    }

    @Test fun pythonMultiLineSignature() {
        val src = "def f(a,\n      b):\n    return a + b\nx = 1\n"
        val r = CodeFolding.detect(src, Language.PYTHON)
        assertEquals(listOf(1), r.map { it.headerLine })
        assertEquals(2, r[0].lastLine)
    }

    @Test fun pythonMultiLineStatementInBodyIsIncluded() {
        val src = "def f():\n    x = [\n1,\n]\ny = 2\n"
        val r = CodeFolding.detect(src, Language.PYTHON)
        assertEquals(listOf(0), r.map { it.headerLine })
        assertEquals(3, r[0].lastLine)
    }

    // ── FoldView: display text and position mapping ──

    @Test fun foldedCShowsPlaceholderAndHidesLines() {
        val v = fold(cMain, Language.C, 2)
        assertEquals("#include <stdio.h>\n\nint main(void) {" + CodeFolding.PLACEHOLDER + "}", v.displayText())
        assertEquals(listOf(0, 1, 2), v.visibleLines)
    }

    @Test fun foldedPythonShowsPlaceholderAndHidesLines() {
        val v = fold(py, Language.PYTHON, 2)
        assertTrue(v.displayText().contains("def main():" + CodeFolding.PLACEHOLDER + "\n    # trailing comment\n# top comment"))
        assertEquals(listOf(0, 1, 2, 7, 8, 9, 10, 11), v.visibleLines)
    }

    @Test fun nothingFoldedIsIdentity() {
        val v = fold(cMain, Language.C)
        assertEquals(cMain, v.displayText())
        for (o in 0..cMain.length) {
            assertEquals(o, v.toTransformed(o))
            assertEquals(o, v.toOriginal(o))
        }
    }

    @Test fun innerFoldInsideFoldedOuterIsCoveredByIt() {
        val v = fold(cMain, Language.C, 2, 3)
        assertEquals(1, v.hidden.size)
        assertEquals(2, v.hidden[0].headerLine)
    }

    @Test fun twoSeparateFoldsBothCollapse() {
        val src = "void a() {\n    x();\n}\nvoid b() {\n    y();\n}\n"
        val v = fold(src, Language.C, 0, 3)
        assertEquals(
            "void a() {" + CodeFolding.PLACEHOLDER + "}\nvoid b() {" + CodeFolding.PLACEHOLDER + "}\n",
            v.displayText(),
        )
        assertEquals(listOf(0, 3, 6), v.visibleLines)
    }

    /** The mapping every editor feature relies on: in range, monotonic, exact outside folds. */
    @Test fun mappingIsConsistentForEveryOffset() {
        val cases = listOf(
            Triple(cMain, Language.C, intArrayOf(2)),
            Triple(cMain, Language.C, intArrayOf(3)),
            Triple(py, Language.PYTHON, intArrayOf(2, 10)),
            Triple("void a() {\n    x();\n}\nvoid b() {\n    y();\n}\n", Language.C, intArrayOf(0, 3)),
        )
        for ((src, lang, lines) in cases) {
            val v = fold(src, lang, *lines)
            val shown = v.displayText()
            var prev = -1
            for (o in 0..src.length) {
                val t = v.toTransformed(o)
                assertTrue("in range: $o -> $t", t in 0..shown.length)
                assertTrue("monotonic at $o", t >= prev)
                prev = t
                // Caret positions strictly inside a fold are hidden; the char at hideStart
                // itself (the header's '\n') is replaced by the placeholder.
                val caretHidden = v.hidden.any { o > it.hideStart && o < it.hideEnd }
                val charHidden = v.hidden.any { o >= it.hideStart && o < it.hideEnd }
                if (!caretHidden) assertEquals("round trip at $o", o, v.toOriginal(t))
                if (!charHidden && o < src.length) assertEquals("same char at $o", src[o], shown[t])
            }
            for (t in 0..shown.length) assertTrue(v.toOriginal(t) in 0..src.length)
        }
    }

    @Test fun hiddenOffsetsLandOnThePlaceholder() {
        val v = fold(cMain, Language.C, 2)
        val r = v.hidden[0]
        val placeholderStart = r.hideStart
        assertEquals(placeholderStart, v.toTransformed(r.hideStart + 5))
        assertEquals(placeholderStart + CodeFolding.PLACEHOLDER.length, v.toTransformed(r.hideEnd))
        // Inside the placeholder -> just before the fold.
        assertEquals(r.hideStart, v.toOriginal(placeholderStart + 1))
    }

    @Test fun placeholderAtFindsTheTappedFold() {
        val v = fold(cMain, Language.C, 2)
        val r = v.hidden[0]
        assertEquals(r, v.placeholderAt(r.hideStart + 1))
        assertNull(v.placeholderAt(0))
        assertNull(fold(cMain, Language.C).placeholderAt(r.hideStart + 1))
    }

    @Test fun caretStepsOverAFoldedBlock() {
        val v = fold(cMain, Language.C, 2)
        val r = v.hidden[0]
        assertEquals(r.hideEnd, v.skipHidden(r.hideStart + 3, forward = true))
        assertEquals(r.hideStart, v.skipHidden(r.hideStart + 3, forward = false))
        assertEquals(0, v.skipHidden(0, forward = true))
    }

    // ── Keeping folds across edits ──

    private fun remapAfter(old: String, new: String, lang: Language, folded: Set<Int>) =
        CodeFolding.remap(old, new, folded, CodeFolding.detect(old, lang), CodeFolding.detect(new, lang))

    @Test fun lineAddedAboveMovesTheFold() {
        val new = "// new\n$cMain"
        assertEquals(setOf(3), remapAfter(cMain, new, Language.C, setOf(2)))
    }

    @Test fun enterAtEndOfLineAboveMovesTheFold() {
        val at = cMain.indexOf("\nint main")
        val new = cMain.substring(0, at) + "\n" + cMain.substring(at)
        assertEquals(setOf(3), remapAfter(cMain, new, Language.C, setOf(2)))
    }

    @Test fun lineRemovedAboveMovesTheFold() {
        val new = cMain.replaceFirst("#include <stdio.h>\n", "")
        assertEquals(setOf(1), remapAfter(cMain, new, Language.C, setOf(2)))
    }

    @Test fun editInsideTheBlockOpensIt() {
        val new = cMain.replace("return 0;", "return 1;")
        assertEquals(emptySet<Int>(), remapAfter(cMain, new, Language.C, setOf(2)))
    }

    @Test fun typingOnTheHeaderLineOpensIt() {
        val at = cMain.indexOf(" {", cMain.indexOf("int main"))
        val new = cMain.substring(0, at) + " /*x*/" + cMain.substring(at)
        assertEquals(emptySet<Int>(), remapAfter(cMain, new, Language.C, setOf(2)))
    }

    @Test fun editAfterTheBlockKeepsIt() {
        val new = "$cMain\nint g;\n"
        assertEquals(setOf(2), remapAfter(cMain, new, Language.C, setOf(2)))
    }

    @Test fun foldGoneWhenBlockIsDeleted() {
        assertEquals(emptySet<Int>(), remapAfter(cMain, "int x;\n", Language.C, setOf(2)))
    }

    @Test fun pythonLineAddedAboveMovesTheFold() {
        val new = "# header\n$py"
        assertEquals(setOf(3, 11), remapAfter(py, new, Language.PYTHON, setOf(2, 10)))
    }

    // ── Caret rules ──

    @Test fun caretInsideAFoldOpensIt() {
        val regions = CodeFolding.detect(cMain, Language.C)
        val r = regions.first { it.headerLine == 2 }
        assertEquals(emptySet<Int>(), CodeFolding.unfoldAt(setOf(2), regions, r.hideStart + 4))
        // At the edges the caret is visible: the fold stays.
        assertEquals(setOf(2), CodeFolding.unfoldAt(setOf(2), regions, r.hideStart))
        assertEquals(setOf(2), CodeFolding.unfoldAt(setOf(2), regions, r.hideEnd))
    }

    @Test fun nestedFoldsAroundTheCaretAllOpen() {
        val regions = CodeFolding.detect(cMain, Language.C)
        val inner = cMain.indexOf("printf")
        assertEquals(emptySet<Int>(), CodeFolding.unfoldAt(setOf(2, 3), regions, inner))
    }

    @Test fun foldStateTogglesAndOpensWhenTheCaretMovesIn() {
        val state = FoldState()
        var v = state.update(cMain, Language.C, 0, 0, enabled = true)
        assertTrue(v.hidden.isEmpty())
        state.toggle(2)
        v = state.update(cMain, Language.C, 0, 0, enabled = true)
        assertEquals(listOf(2), v.hidden.map { it.headerLine })
        // Same caret: still folded. Caret moved inside: opened.
        v = state.update(cMain, Language.C, 0, 0, enabled = true)
        assertEquals(1, v.hidden.size)
        val inside = cMain.indexOf("return 0")
        v = state.update(cMain, Language.C, inside, inside, enabled = true)
        assertTrue(v.hidden.isEmpty())
    }

    @Test fun foldStateFollowsEditsAboveTheBlock() {
        val state = FoldState()
        state.update(cMain, Language.C, 0, 0, enabled = true)
        state.toggle(2)
        val v = state.update("// new\n$cMain", Language.C, 7, 7, enabled = true)
        assertEquals(listOf(3), v.hidden.map { it.headerLine })
    }

    /** Settings › Code Folding off and on again, same text: the blocks come back. */
    @Test fun foldStateReenabledDetectsBlocksAgain() {
        val state = FoldState()
        assertEquals(listOf(2, 3), state.update(cMain, Language.C, 0, 0, enabled = true).regions.map { it.headerLine })
        assertTrue(state.update(cMain, Language.C, 0, 0, enabled = false).regions.isEmpty())
        val v = state.update(cMain, Language.C, 0, 0, enabled = true)
        assertEquals(listOf(2, 3), v.regions.map { it.headerLine })
        state.toggle(2)
        assertEquals(listOf(2), state.update(cMain, Language.C, 0, 0, enabled = true).hidden.map { it.headerLine })
    }

    @Test fun foldStateDisabledShowsEverything() {
        val state = FoldState()
        state.update(cMain, Language.C, 0, 0, enabled = true)
        state.toggle(2)
        val v = state.update(cMain, Language.RUST, 0, 0, enabled = false)
        assertTrue(v.hidden.isEmpty())
        assertEquals(cMain, v.displayText())
    }
}
