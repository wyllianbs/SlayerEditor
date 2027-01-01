package com.slayereditor.app.ui.editor

/**
 * The editor always shows indentation as spaces (Compose lays a tab out as a tiny,
 * non-monospace gap), but a file indented with tabs must keep its tabs on disk:
 * Makefiles require them, and many projects mandate them. So tabs are expanded when
 * a file is opened and leading indentation is turned back into tabs when it is saved.
 */
object Indentation {
    /**
     * Only the tabs of each line's indentation become [width] spaces; a tab after the
     * first other character (alignment, a tab inside a string, a TSV column) stays a
     * tab. [retabLeading] restores exactly these, so opening and saving a file never
     * changes its tabs elsewhere.
     */
    fun expandLeadingTabs(text: String, width: Int): String {
        if (text.indexOf('\t') < 0) return text
        val spaces = " ".repeat(width.coerceAtLeast(1))
        val out = StringBuilder(text.length + 64)
        var atIndent = true
        for (c in text) {
            when {
                c == '\n' -> { atIndent = true; out.append(c) }
                c == '\t' && atIndent -> out.append(spaces)
                c == ' ' || c == '\t' -> out.append(c)
                else -> { atIndent = false; out.append(c) }
            }
        }
        return out.toString()
    }

    /** Result of [expandInsertedTabs]: the new text and the new caret. */
    data class Expanded(val text: String, val caret: Int)

    /**
     * Tabs just typed or pasted into [text] (the range [from]..[to]) that sit in a line's
     * indentation become [width] spaces, like the Tab key; a lone typed tab always does.
     * Tabs inside pasted code (strings, alignment) and tabs elsewhere in the file are
     * kept. [caret] is moved by the spaces added before it.
     */
    fun expandInsertedTabs(text: String, from: Int, to: Int, caret: Int, width: Int): Expanded {
        val start = from.coerceIn(0, text.length)
        val end = to.coerceIn(start, text.length)
        if (text.indexOf('\t', start).let { it < 0 || it >= end }) return Expanded(text, caret)
        val w = width.coerceAtLeast(1)
        val single = end - start == 1
        val out = StringBuilder(text.length + 16)
        out.append(text, 0, start)
        var shift = 0
        val lineStart = text.lastIndexOf('\n', start - 1) + 1
        var atIndent = (lineStart until start).all { text[it] == ' ' || text[it] == '\t' }
        for (i in start until end) {
            val c = text[i]
            if (c == '\n') { atIndent = true; out.append(c); continue }
            if (c == '\t' && (atIndent || single)) {
                repeat(w) { out.append(' ') }
                if (i < caret) shift += w - 1
                continue
            }
            if (c != ' ' && c != '\t') atIndent = false
            out.append(c)
        }
        out.append(text, end, text.length)
        return Expanded(out.toString(), caret + shift)
    }

    /**
     * Turns the leading spaces of each line back into tabs, [width] spaces per tab; a
     * remainder shorter than [width] stays as spaces (alignment). Only the indentation
     * changes, never the rest of a line.
     *
     * [original] is the file as it was on disk: a line still shown exactly as it was
     * opened gets its original indentation back, so lines the user did not touch never
     * change (a space-indented line in a tab-indented file stays spaces, "  \t" stays).
     */
    fun retabLeading(text: String, width: Int, original: String? = null): String {
        val w = width.coerceAtLeast(1)
        // Shown line -> the original lines that are shown that way, in file order.
        val untouched = HashMap<String, ArrayDeque<String>>()
        if (original != null && original.indexOf('\t') >= 0) {
            for (line in original.split('\n')) {
                untouched.getOrPut(expandLeadingTabs(line, w)) { ArrayDeque() }.addLast(line)
            }
        }
        val out = StringBuilder(text.length)
        var i = 0
        val n = text.length
        while (i < n) {
            val nl = text.indexOf('\n', i)
            val end = if (nl < 0) n else nl
            val line = text.substring(i, end)
            val kept = untouched[line]?.removeFirstOrNull()
            if (kept != null) out.append(kept) else retabLine(line, w, out)
            if (nl >= 0) out.append('\n')
            i = end + 1
        }
        return out.toString()
    }

    private fun retabLine(line: String, w: Int, out: StringBuilder) {
        var spaces = 0
        var j = 0
        while (j < line.length && (line[j] == ' ' || line[j] == '\t')) {
            spaces += if (line[j] == '\t') w else 1
            j++
        }
        // A whitespace-only line keeps its text as is: nothing to indent.
        if (j < line.length && line[j] != '\r') {
            repeat(spaces / w) { out.append('\t') }
            repeat(spaces % w) { out.append(' ') }
            out.append(line, j, line.length)
        } else {
            out.append(line)
        }
    }

    /** How a file is indented: with tabs or spaces, and the indent width. */
    data class Detected(val useTabs: Boolean, val width: Int)

    /**
     * Looks at the first lines' indentation. Null when nothing is indented. Tabs win
     * when at least as many lines start with a tab as with spaces. Makefiles always
     * use tabs (their recipes require them).
     */
    fun detect(text: String, fileName: String = ""): Detected? {
        var tabLines = 0
        var spaceLines = 0
        var minSpaces = Int.MAX_VALUE
        for (line in text.lineSequence().take(200)) {
            if (line.isEmpty()) continue
            when (line[0]) {
                '\t' -> tabLines++
                ' ' -> {
                    val count = line.takeWhile { it == ' ' }.length
                    // A line of only spaces says nothing about the indent style.
                    if (count == line.length) continue
                    spaceLines++
                    if (count in 2..8 && count < minSpaces) minSpaces = count
                }
            }
        }
        val makefile = isMakefile(fileName)
        if (tabLines == 0 && spaceLines == 0) return if (makefile) Detected(true, 4) else null
        val size = if (minSpaces in 2..8) minSpaces else 4
        return Detected(useTabs = makefile || (tabLines > 0 && tabLines >= spaceLines), width = size)
    }

    fun isMakefile(fileName: String): Boolean {
        val name = fileName.substringAfterLast('/')
        return name == "Makefile" || name == "makefile" || name == "GNUmakefile" ||
            name.endsWith(".mk") || name.endsWith(".mak")
    }
}
