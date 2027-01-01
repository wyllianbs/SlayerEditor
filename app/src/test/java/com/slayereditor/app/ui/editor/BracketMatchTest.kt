package com.slayereditor.app.ui.editor

import com.slayereditor.app.data.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BracketMatchTest {

    private fun m(text: String, caret: Int, lang: Language = Language.C) =
        BracketMatch.match(text, caret, lang)

    @Test fun caretAfterOpenBraceMatchesCloser() {
        val s = "int main() { return 0; }"
        val open = s.indexOf('{')
        val close = s.lastIndexOf('}')
        assertEquals(open to close, m(s, open + 1))
    }

    @Test fun caretBeforeOpenBraceMatches() {
        val s = "int main() { return 0; }"
        val open = s.indexOf('{')
        assertEquals(open to s.lastIndexOf('}'), m(s, open))
    }

    @Test fun caretAfterCloserMatchesOpenerBackwards() {
        val s = "f(a, g(b), c)"
        val close = s.lastIndexOf(')')
        assertEquals(close to s.indexOf('('), m(s, close + 1))
    }

    @Test fun caretBeforeCloserMatches() {
        val s = "f(a, g(b), c)"
        val close = s.lastIndexOf(')')
        assertEquals(close to s.indexOf('('), m(s, close))
    }

    @Test fun handlesAllThreeDelimiters() {
        val s = "a[0] = (b + c);"
        assertEquals(s.indexOf('[') to s.indexOf(']'), m(s, s.indexOf('[') + 1))
        assertEquals(s.indexOf('(') to s.indexOf(')'), m(s, s.indexOf('(') + 1))
    }

    @Test fun nesting() {
        val s = "(([[{}]]))"
        // caret after the first '(' matches the last ')'
        assertEquals(0 to s.length - 1, m(s, 1))
        // the inner {}
        assertEquals(s.indexOf('{') to s.indexOf('}'), m(s, s.indexOf('{') + 1))
    }

    @Test fun theBracketJustLeftWinsOverTheOneJustRight() {
        val s = ")(" // caret between: left ')' is checked first
        // ')' has no opener before it -> no match from the left; then '(' has no closer -> none
        assertNull(m(s, 1))
        val s2 = "()" // caret at 1: left '(' matches ')'
        assertEquals(0 to 1, m(s2, 1))
    }

    @Test fun noMatchWhenCaretNotOnABracket() {
        assertNull(m("int x = 1;", 4))
    }

    @Test fun unbalancedHasNoMatch() {
        assertNull(m("foo(bar", "foo".length + 1))
        assertNull(m("a)b", 2))
    }

    @Test fun selectionNotCollapsedIsIgnoredByCaller() {
        // match() itself only takes a caret; the editor passes null when a range is selected.
        // Here we just confirm a normal caret still works.
        assertEquals(0 to 1, m("{}", 1))
    }

    // ── Strings and comments are ignored ──

    @Test fun braceInStringIsIgnored() {
        val s = "char *p = \"{\"; { x(); }"
        val realOpen = s.lastIndexOf('{')
        assertEquals(realOpen to s.lastIndexOf('}'), m(s, realOpen + 1))
        // caret after the brace inside the string -> no match
        val strBrace = s.indexOf('{')
        assertNull(m(s, strBrace + 1))
    }

    @Test fun braceInLineCommentIsIgnored() {
        val s = "{\n  // }\n}"
        assertEquals(0 to s.lastIndexOf('}'), m(s, 1))
    }

    @Test fun braceInBlockCommentIsIgnored() {
        val s = "{ /* } */ }"
        assertEquals(0 to s.lastIndexOf('}'), m(s, 1))
    }

    @Test fun pythonHashCommentIgnored() {
        val s = "d = {\n    # }\n}"
        assertEquals(s.indexOf('{') to s.lastIndexOf('}'), m(s, s.indexOf('{') + 1, Language.PYTHON))
    }

    @Test fun pythonTripleQuotedStringIgnored() {
        val s = "def f():\n    x = \"\"\"}{\"\"\"\n    return (1)"
        val open = s.indexOf('(')
        assertEquals(open to s.indexOf(')'), m(s, open + 1, Language.PYTHON))
    }

    @Test fun jsTemplateLiteralIgnored() {
        val s = "const x = `a{b}c`; (y)"
        val open = s.indexOf('(')
        assertEquals(open to s.indexOf(')'), m(s, open + 1, Language.JAVASCRIPT))
    }

    @Test fun escapedQuoteInStringDoesNotEndIt() {
        val s = "a = \"x \\\" {\" ; (z)"
        val open = s.indexOf('(')
        assertEquals(open to s.indexOf(')'), m(s, open + 1))
    }
}
