package com.slayereditor.app.ui.editor

import com.slayereditor.app.data.Language

/**
 * Matching of (), [] and {} for highlighting the pair next to the caret.
 * Brackets inside strings and comments are ignored, so they never pull a match.
 */
object BracketMatch {
    private const val OPEN = "([{"
    private const val CLOSE = ")]}"

    /**
     * The pair to highlight when the caret is at [caret]: the bracket just before
     * the caret wins over the one just after it (like typing a closing bracket).
     * Returns the two offsets (the bracket and its match), or null.
     */
    fun match(text: String, caret: Int, language: Language): Pair<Int, Int>? {
        if (text.isEmpty()) return null
        // Most caret moves are not next to a bracket: answer without scanning the file.
        val near = intArrayOf(caret - 1, caret).any { it in text.indices && (text[it] in OPEN || text[it] in CLOSE) }
        if (!near) return null
        val code = codeMask(text, language)
        for (pos in intArrayOf(caret - 1, caret)) {
            if (pos < 0 || pos >= text.length || !code[pos]) continue
            if (text[pos] in OPEN || text[pos] in CLOSE) {
                val m = findMatch(text, pos, code)
                if (m >= 0) return pos to m
            }
        }
        return null
    }

    /** The matching bracket for the one at [pos], scanning in the right direction; -1 if none. */
    internal fun findMatch(text: String, pos: Int, code: BooleanArray): Int {
        val c = text[pos]
        val openIdx = OPEN.indexOf(c)
        if (openIdx >= 0) {
            val close = CLOSE[openIdx]
            var depth = 0
            var j = pos
            while (j < text.length) {
                if (code[j]) {
                    if (text[j] == c) depth++
                    else if (text[j] == close) { depth--; if (depth == 0) return j }
                }
                j++
            }
            return -1
        }
        val closeIdx = CLOSE.indexOf(c)
        if (closeIdx >= 0) {
            val open = OPEN[closeIdx]
            var depth = 0
            var j = pos
            while (j >= 0) {
                if (code[j]) {
                    if (text[j] == c) depth++
                    else if (text[j] == open) { depth--; if (depth == 0) return j }
                }
                j--
            }
        }
        return -1
    }

    /**
     * Marks every position that is real code (true), i.e. not inside a line or
     * block comment, a string, or a Python triple-quoted string. Generic enough
     * for the built-in languages (C, C++, JavaScript, Python).
     */
    internal fun codeMask(text: String, language: Language): BooleanArray {
        val n = text.length
        val mask = BooleanArray(n) { true }
        val line = language.singleLineComment
        val blockStart = language.multiLineCommentStart
        val blockEnd = language.multiLineCommentEnd
        val jsBacktick = language == Language.JAVASCRIPT
        val isPython = language == Language.PYTHON
        fun hide(from: Int, to: Int) { for (k in from until minOf(to, n)) mask[k] = false }
        // Python docstrings and C-family block comments: the regions skipped whole (built once, not per character).
        val triples = if (isPython) listOf("\"\"\"", "'''")
                      else if (blockStart.isNotEmpty() && blockStart != blockEnd) listOf(blockStart) else emptyList()

        var i = 0
        while (i < n) {
            val c = text[i]
            if (line.isNotEmpty() && text.startsWith(line, i)) {
                val end = text.indexOf('\n', i).let { if (it < 0) n else it }
                hide(i, end); i = end; continue
            }
            var skipped = false
            for (t in triples) {
                if (text.startsWith(t, i)) {
                    val closeTok = if (isPython) t else blockEnd
                    val e = text.indexOf(closeTok, i + t.length)
                    val end = if (e < 0) n else e + closeTok.length
                    hide(i, end); i = end; skipped = true; break
                }
            }
            if (skipped) continue
            if (c == '"' || c == '\'' || (jsBacktick && c == '`')) {
                val multiline = c == '`'
                var j = i + 1
                while (j < n) {
                    val ch = text[j]
                    when {
                        ch == '\\' -> { j += 2; continue }
                        ch == c -> { j++; break }
                        ch == '\n' && !multiline -> break
                    }
                    j++
                }
                hide(i, minOf(j, n)); i = j; continue
            }
            i++
        }
        return mask
    }
}
