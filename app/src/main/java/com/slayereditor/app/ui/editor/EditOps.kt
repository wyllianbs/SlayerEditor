package com.slayereditor.app.ui.editor

import com.slayereditor.app.data.Language

/** Pure text math for editor actions (Cut / Copy, auto-closing pairs). */
object EditOps {
    /**
     * The range Cut/Copy should act on: the selection when there is one, otherwise
     * the whole current line including its trailing newline (like VS Code), so the
     * actions are still useful without a manual selection. Returns [start, end).
     */
    fun target(text: String, selStart: Int, selEnd: Int): Pair<Int, Int> {
        if (text.isEmpty()) return 0 to 0
        if (selStart != selEnd) return minOf(selStart, selEnd) to maxOf(selStart, selEnd)
        val caret = selEnd.coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', caret - 1).let { if (it < 0) 0 else it + 1 }
        val nl = text.indexOf('\n', caret)
        val end = if (nl < 0) text.length else nl + 1
        return lineStart to end
    }

    /**
     * Whether a single quote just typed at [quotePos] in [text] should get its closing
     * quote. Not after a letter or digit, where it is an apostrophe ("don't", "it's"),
     * except Python string prefixes (f'', rb''); never in Rust, where 'a is a lifetime.
     */
    fun autoClosesSingleQuote(text: String, quotePos: Int, language: Language): Boolean {
        if (language == Language.RUST) return false
        val prev = text.getOrNull(quotePos - 1) ?: return true
        if (!prev.isLetterOrDigit() && prev != '_') return true
        if (language != Language.PYTHON) return false
        var start = quotePos
        while (start > 0 && (text[start - 1].isLetterOrDigit() || text[start - 1] == '_')) start--
        val word = text.substring(start, quotePos)
        return word.length <= 2 && word.all { it in "rRbBuUfF" }
    }

    /**
     * Where [new] differs from [old]: the range [start, end) of [new] that was typed or
     * pasted (empty for a pure deletion), found from the common prefix and suffix.
     */
    fun insertedRange(old: String, new: String): Pair<Int, Int> {
        val max = minOf(old.length, new.length)
        var p = 0
        while (p < max && old[p] == new[p]) p++
        var q = 0
        while (q < max - p && old[old.length - 1 - q] == new[new.length - 1 - q]) q++
        return p to (new.length - q).coerceAtLeast(p)
    }

    private const val CLOSERS = ")]}"

    /**
     * Typing a closing bracket right before the same bracket (usually the one inserted
     * with its opener) steps over it instead of adding a second one, like the quotes.
     * [new] is [old] with one char typed at [caret]-1; returns the text to keep or null.
     */
    fun stepOverCloser(old: String, new: String, caret: Int): String? {
        if (new.length != old.length + 1 || caret < 1 || caret > new.length - 1) return null
        val typed = new[caret - 1]
        if (typed !in CLOSERS || new[caret] != typed) return null
        if (!new.regionMatches(0, old, 0, caret - 1) || !new.regionMatches(caret, old, caret - 1, old.length - caret + 1)) return null
        return old
    }

    /**
     * Backspace on an opener whose closer follows right after it (an empty pair, as
     * auto-close leaves it) removes both. [old] had the caret at [deleted]+1 and [new]
     * is [old] without the char at [deleted]; returns the text without the pair or null.
     */
    fun deleteEmptyPair(old: String, new: String, deleted: Int): String? {
        if (new.length != old.length - 1 || deleted < 0 || deleted + 1 >= old.length) return null
        val open = old[deleted]
        val close = when (open) {
            '(' -> ')'; '[' -> ']'; '{' -> '}'; '"' -> '"'; '\'' -> '\''
            else -> return null
        }
        if (old[deleted + 1] != close) return null
        if (!new.regionMatches(0, old, 0, deleted) || !new.regionMatches(deleted, old, deleted + 1, old.length - deleted - 1)) return null
        return new.removeRange(deleted, deleted + 1)
    }

    private fun isWord(c: Char) = c.isLetterOrDigit() || c == '_'

    /** Where Ctrl+Left goes from [pos]: the start of the word before it (spaces skipped). */
    fun wordLeft(text: String, pos: Int): Int {
        var i = pos.coerceIn(0, text.length)
        while (i > 0 && !isWord(text[i - 1]) && text[i - 1] != '\n') i--
        if (i > 0 && text[i - 1] == '\n' && i == pos) return i - 1
        while (i > 0 && isWord(text[i - 1])) i--
        return i
    }

    /** Where Ctrl+Right goes from [pos]: the end of the next word (spaces skipped). */
    fun wordRight(text: String, pos: Int): Int {
        var i = pos.coerceIn(0, text.length)
        while (i < text.length && !isWord(text[i]) && text[i] != '\n') i++
        if (i < text.length && text[i] == '\n' && i == pos) return i + 1
        while (i < text.length && isWord(text[i])) i++
        return i
    }

    /** The result of [indentLines]: the new text and the selection that covers the same lines. */
    data class Lines(val text: String, val start: Int, val end: Int)

    /**
     * Tab / Shift+Tab on a selection: every line it touches gets [unit] added in front, or
     * up to [unit]'s width of leading spaces (or one tab) removed.
     */
    fun indentLines(text: String, selStart: Int, selEnd: Int, unit: String, outdent: Boolean): Lines {
        val s = minOf(selStart, selEnd).coerceIn(0, text.length)
        var e = maxOf(selStart, selEnd).coerceIn(0, text.length)
        // A selection ending at the start of a line does not take that line in.
        if (e > s && text[e - 1] == '\n') e--
        val first = text.lastIndexOf('\n', s - 1) + 1
        val out = StringBuilder(text.length + 64).append(text, 0, first)
        var i = first
        var newStart = s
        var newEnd = maxOf(selStart, selEnd)
        while (i <= e) {
            val lineEnd = text.indexOf('\n', i).let { if (it < 0) text.length else it }
            val delta = if (!outdent) {
                out.append(unit); unit.length
            } else {
                var k = 0
                if (i < text.length && text[i] == '\t') k = 1 else while (k < unit.length && i + k < lineEnd && text[i + k] == ' ') k++
                -k
            }
            out.append(text, i - minOf(0, delta), lineEnd)
            if (i <= s) newStart = maxOf(i, s + delta)
            newEnd += delta
            if (lineEnd >= text.length) { i = lineEnd + 1; break }
            out.append('\n')
            i = lineEnd + 1
        }
        if (i <= text.length) out.append(text, i, text.length)
        return Lines(out.toString(), newStart.coerceIn(0, out.length), newEnd.coerceIn(0, out.length))
    }
}
