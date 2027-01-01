package com.slayereditor.app.ui.editor

import com.slayereditor.app.data.Language

/**
 * A foldable block. [headerLine] stays visible; when folded, the characters
 * [hideStart, hideEnd) collapse into [CodeFolding.PLACEHOLDER].
 *
 * - Braces (C, C++, JS): hideStart is the end of the header line and hideEnd the
 *   closing '}', so a folded block reads `int main() { … }`.
 * - Python: hideStart is the end of the header line and hideEnd the end of the
 *   block's last line, so it reads `def f(): … `.
 *
 * Lines headerLine+1..lastLine are hidden while folded (0-based).
 */
data class FoldRegion(val headerLine: Int, val lastLine: Int, val hideStart: Int, val hideEnd: Int)

/** Pure folding logic: block detection, keeping folds across edits, and caret rules. */
object CodeFolding {
    const val PLACEHOLDER = " … "

    /** Every file folds: by its braces, Python's colons, or else by indentation. */
    @Suppress("UNUSED_PARAMETER")
    fun supports(language: Language): Boolean = true

    /** Foldable blocks of [text], one per header line, sorted by position. */
    fun detect(text: String, language: Language): List<FoldRegion> = when (language) {
        Language.PYTHON -> detectPython(text)
        // Custom languages show as C or JavaScript: a file with no braces at all (Ruby, Lua)
        // folds by its indentation instead. One with braces (an unclosed one while typing
        // included) only by them.
        Language.C, Language.CPP -> if ('{' in text) detectBraces(text, backtickStrings = false) else detectIndentation(text)
        Language.JAVASCRIPT -> if ('{' in text) detectBraces(text, backtickStrings = true) else detectIndentation(text)
        // Go: `raw strings` (no escapes in them), 'runes' like C chars.
        Language.GO -> detectBraces(text, backtickStrings = true, rawBackticks = true)
        // Rust: 'a is a lifetime, not the start of a char: only 'x' and '\n' are chars.
        Language.RUST -> detectBraces(text, backtickStrings = false, rustQuotes = true)
        // Plain text, shell scripts, YAML, Markdown lists...: by indentation.
        Language.TEXT -> detectIndentation(text)
    }

    // ── Braces ──

    private fun detectBraces(
        text: String,
        backtickStrings: Boolean,
        rawBackticks: Boolean = false,
        rustQuotes: Boolean = false,
    ): List<FoldRegion> {
        val starts = lineStarts(text)
        val open = ArrayList<Int>()
        val byHeader = HashMap<Int, FoldRegion>()
        val n = text.length
        var i = 0
        while (i < n) {
            val c = text[i]
            val next = if (i + 1 < n) text[i + 1] else '\u0000'
            when {
                c == '/' && next == '/' -> { i = text.indexOf('\n', i).let { if (it < 0) n else it }; continue }
                c == '/' && next == '*' -> { val e = text.indexOf("*/", i + 2); i = if (e < 0) n else e + 2; continue }
                c == '\'' && rustQuotes -> { i = skipRustQuote(text, i); continue }
                c == '"' || c == '\'' || (backtickStrings && c == '`') -> {
                    i = skipString(text, i, multiline = c == '`', escapes = !(rawBackticks && c == '`')); continue
                }
                c == '{' -> open.add(i)
                c == '}' -> if (open.isNotEmpty()) {
                    val o = open.removeAt(open.size - 1)
                    val header = lineOf(starts, o)
                    val last = lineOf(starts, i)
                    if (last > header) {
                        val region = FoldRegion(header, last, lineEnd(text, o), i)
                        // Two blocks opening on one line: keep the outer (longer) one.
                        val prev = byHeader[header]
                        if (prev == null || prev.hideEnd < region.hideEnd) byHeader[header] = region
                    }
                }
            }
            i++
        }
        return byHeader.values.sortedBy { it.hideStart }
    }

    /** Index just past the string starting at [start]; an unclosed one stops at its line end. */
    private fun skipString(text: String, start: Int, multiline: Boolean, escapes: Boolean = true): Int {
        val quote = text[start]
        var j = start + 1
        while (j < text.length) {
            val ch = text[j]
            when {
                ch == '\\' && escapes -> { j += 2; continue }
                ch == quote -> return j + 1
                ch == '\n' && !multiline -> return j
            }
            j++
        }
        return text.length
    }

    /**
     * Past a Rust quote at [start]: a char literal ('x', '\n', '\u{1F600}') is skipped
     * whole; anything else is a lifetime or label ('a, 'static, 'outer:), just the quote.
     */
    private fun skipRustQuote(text: String, start: Int): Int {
        val n = text.length
        if (start + 1 < n && text[start + 1] == '\\') {
            var j = start + 2
            while (j < n && j <= start + 12 && text[j] != '\'' && text[j] != '\n') j++
            return if (j < n && text[j] == '\'') j + 1 else start + 1
        }
        // One character (a surrogate pair counts as one) followed by the closing quote.
        val width = if (start + 1 < n && Character.isHighSurrogate(text[start + 1])) 2 else 1
        val close = start + 1 + width
        return if (close < n && text[close] == '\'' && text[start + 1] != '\n') close + 1 else start + 1
    }

    // ── Indentation (any other language) ──

    /**
     * A line followed by more indented lines (blank ones in between do not count) folds
     * them, up to the last of them, as editors do for languages they have no rules for.
     * A tab counts as 4 columns.
     */
    private fun detectIndentation(text: String): List<FoldRegion> {
        val starts = lineStarts(text)
        val count = starts.size
        val ends = IntArray(count) { k -> if (k + 1 < count) starts[k + 1] - 1 else text.length }
        // Indent of each line, -1 for a blank one.
        val indent = IntArray(count) { k ->
            var col = 0
            var j = starts[k]
            while (j < ends[k] && (text[j] == ' ' || text[j] == '\t')) { col += if (text[j] == '\t') 4 else 1; j++ }
            if (j >= ends[k] || text[j] == '\r') -1 else col
        }
        // One pass with a stack of open headers (every key reruns this: linear, never a
        // scan ahead from each line). A line closes the headers indented at least as much.
        val out = ArrayList<FoldRegion>()
        val open = ArrayList<Int>()
        var prev = -1 // last non-blank line seen
        fun close(h: Int) { if (prev > h) out.add(FoldRegion(h, prev, ends[h], ends[prev])) }
        for (k in 0 until count) {
            if (indent[k] < 0) continue
            while (open.isNotEmpty() && indent[open.last()] >= indent[k]) close(open.removeAt(open.size - 1))
            open.add(k)
            prev = k
        }
        while (open.isNotEmpty()) close(open.removeAt(open.size - 1))
        return out.sortedBy { it.hideStart }
    }

    // ── Python ──

    private class PyLine(
        val start: Int,
        val end: Int,          // index of '\n' (or text length)
        val indent: Int,
        val blank: Boolean,    // empty, whitespace or comment only
        val continuation: Boolean, // starts inside brackets, a triple-quoted string or after '\'
        val headerColon: Boolean,  // ends (outside strings/comments/brackets) with ':'
    )

    private fun detectPython(text: String): List<FoldRegion> {
        val lines = scanPython(text)
        // A continuation line belongs to the logical line above; use that line's indent.
        val logicalIndent = IntArray(lines.size)
        for ((k, l) in lines.withIndex()) {
            logicalIndent[k] = if (l.continuation && k > 0) logicalIndent[k - 1] else l.indent
        }
        val out = ArrayList<FoldRegion>()
        for ((k, l) in lines.withIndex()) {
            if (!l.headerColon) continue
            val base = logicalIndent[k]
            var last = -1
            var j = k + 1
            while (j < lines.size) {
                val m = lines[j]
                if (m.continuation) { if (last >= 0) last = j; j++; continue }
                if (m.blank) { j++; continue }
                if (m.indent <= base) break
                last = j
                j++
            }
            if (last > k) out.add(FoldRegion(k, last, l.end, lines[last].end))
        }
        return out
    }

    private fun scanPython(text: String): List<PyLine> {
        val lines = ArrayList<PyLine>()
        val n = text.length
        var depth = 0            // open ( [ {
        var triple: String? = null
        var backslash = false
        var i = 0
        while (i <= n) {
            val start = i
            val continuation = depth > 0 || triple != null || backslash
            backslash = false
            var indent = 0
            while (i < n && (text[i] == ' ' || text[i] == '\t')) { indent++; i++ }
            var lastSig = '\u0000'
            var sawCode = false
            while (i < n && text[i] != '\n') {
                val c = text[i]
                if (triple != null) {
                    if (text.startsWith(triple, i)) { i += 3; triple = null; lastSig = '"'; sawCode = true; continue }
                    if (c == '\\') i++
                    i++; continue
                }
                when {
                    c == '#' -> { while (i < n && text[i] != '\n') i++; continue }
                    text.startsWith("\"\"\"", i) || text.startsWith("'''", i) -> {
                        triple = text.substring(i, i + 3); i += 3; sawCode = true; lastSig = '"'; continue
                    }
                    c == '"' || c == '\'' -> {
                        var j = i + 1
                        while (j < n && text[j] != c && text[j] != '\n') { if (text[j] == '\\') j++; j++ }
                        i = if (j < n && text[j] == c) j + 1 else j
                        sawCode = true; lastSig = c; continue
                    }
                    c == '(' || c == '[' || c == '{' -> depth++
                    c == ')' || c == ']' || c == '}' -> if (depth > 0) depth--
                }
                if (c != ' ' && c != '\t' && c != '\r') { lastSig = c; sawCode = true }
                i++
            }
            if (triple == null && lastSig == '\\') backslash = true
            val blank = !sawCode && triple == null && !continuation
            // A continuation line may close a multi-line header: "def f(a,\n      b):".
            val headerColon = lastSig == ':' && depth == 0 && triple == null
            lines.add(PyLine(start, minOf(i, n), indent, blank, continuation, headerColon))
            i++ // past '\n' (or past the end on the last line)
        }
        return lines
    }

    // ── Keeping folds across edits ──

    /**
     * Header lines that stay folded after [oldText] became [newText]: a fold the
     * edit touches opens; one after the edit keeps its line; one before it moves
     * by the lines added or removed. Folds whose block no longer exists open too.
     */
    fun remap(
        oldText: String,
        newText: String,
        folded: Set<Int>,
        oldRegions: List<FoldRegion>,
        newRegions: List<FoldRegion>,
    ): Set<Int> {
        if (folded.isEmpty() || oldText == newText) return folded
        val minLen = minOf(oldText.length, newText.length)
        var p = 0
        while (p < minLen && oldText[p] == newText[p]) p++
        var s = 0
        while (s < minLen - p && oldText[oldText.length - 1 - s] == newText[newText.length - 1 - s]) s++
        val editEndOld = oldText.length - s
        val editEndNew = newText.length - s
        val lineDelta = newText.count('\n', p, editEndNew) - oldText.count('\n', p, editEndOld)
        val oldStarts = lineStarts(oldText)
        val newHeaders = newRegions.mapTo(HashSet()) { it.headerLine }
        val out = HashSet<Int>()
        for (h in folded) {
            val r = oldRegions.firstOrNull { it.headerLine == h } ?: continue
            val regionStart = oldStarts[h]
            val insertOnly = p == editEndOld
            val touches = if (insertOnly) p > regionStart && p <= r.hideEnd
                          else p <= r.hideEnd && editEndOld > regionStart
            if (touches) continue
            val before = if (insertOnly) p <= regionStart else editEndOld <= regionStart
            val newHeader = if (before) h + lineDelta else h
            if (newHeader in newHeaders) out.add(newHeader)
        }
        return out
    }

    /** Opens every fold that would hide the caret or a selection end. */
    fun unfoldAt(folded: Set<Int>, regions: List<FoldRegion>, vararg positions: Int): Set<Int> {
        if (folded.isEmpty()) return folded
        return folded.filterTo(HashSet()) { h ->
            val r = regions.firstOrNull { it.headerLine == h } ?: return@filterTo false
            positions.none { pos -> pos > r.hideStart && pos < r.hideEnd }
        }
    }

    // ── Helpers ──

    internal fun lineStarts(text: String): IntArray {
        val out = ArrayList<Int>()
        out.add(0)
        for (k in text.indices) if (text[k] == '\n') out.add(k + 1)
        return out.toIntArray()
    }

    private fun lineOf(starts: IntArray, offset: Int): Int {
        val idx = starts.binarySearch(offset)
        return if (idx >= 0) idx else -idx - 2
    }

    private fun lineEnd(text: String, from: Int): Int = text.indexOf('\n', from).let { if (it < 0) text.length else it }

    private fun String.count(ch: Char, from: Int, to: Int): Int {
        var c = 0
        for (k in from until to) if (this[k] == ch) c++
        return c
    }
}

/**
 * What the editor shows for [text] with some blocks folded, and the two-way
 * mapping between positions in the real text and in the displayed text.
 * [hidden] holds the folded regions actually collapsed: sorted, non-overlapping
 * (a fold inside a folded block is covered by the outer one).
 */
class FoldView private constructor(
    val text: String,
    val regions: List<FoldRegion>,
    val folded: Set<Int>,
    val hidden: List<FoldRegion>,
) {
    private val placeholderLen = CodeFolding.PLACEHOLDER.length

    /** Real position -> displayed position. A hidden position lands on its placeholder's start. */
    fun toTransformed(offset: Int): Int {
        var shift = 0
        for (r in hidden) {
            if (offset <= r.hideStart) break
            if (offset < r.hideEnd) return r.hideStart - shift
            shift += (r.hideEnd - r.hideStart) - placeholderLen
        }
        return offset - shift
    }

    /** Displayed position -> real position. A position inside a placeholder maps to just before the fold. */
    fun toOriginal(offset: Int): Int {
        var shift = 0
        for (r in hidden) {
            val placeholderStart = r.hideStart - shift
            if (offset <= placeholderStart) break
            if (offset < placeholderStart + placeholderLen) return r.hideStart
            shift += (r.hideEnd - r.hideStart) - placeholderLen
        }
        return (offset + shift).coerceIn(0, text.length)
    }

    /** The fold whose placeholder contains displayed [offset] (a tap there opens it), if any. */
    fun placeholderAt(offset: Int): FoldRegion? {
        var shift = 0
        for (r in hidden) {
            val placeholderStart = r.hideStart - shift
            if (offset < placeholderStart) return null
            if (offset <= placeholderStart + placeholderLen) return r
            shift += (r.hideEnd - r.hideStart) - placeholderLen
        }
        return null
    }

    /** True when [offset] sits inside a folded block (hidden by its placeholder). */
    fun isConcealed(offset: Int): Boolean = hidden.any { offset >= it.hideStart && offset < it.hideEnd }

    /** Moves a caret that would land inside a folded block to its edge, in the direction of travel. */
    fun skipHidden(offset: Int, forward: Boolean): Int {
        for (r in hidden) if (offset > r.hideStart && offset < r.hideEnd) return if (forward) r.hideEnd else r.hideStart
        return offset
    }

    /** Real (0-based) line numbers that are on screen, in order. */
    val visibleLines: List<Int> by lazy {
        val count = text.count { it == '\n' } + 1
        if (hidden.isEmpty()) return@lazy List(count) { it }
        val skip = BooleanArray(count)
        for (r in hidden) for (line in r.headerLine + 1..r.lastLine) skip[line] = true
        (0 until count).filter { !skip[it] }
    }

    /** The displayed text as a plain string (the editor builds a styled copy the same way). */
    fun displayText(): String {
        if (hidden.isEmpty()) return text
        val sb = StringBuilder()
        var last = 0
        for (r in hidden) {
            sb.append(text, last, r.hideStart).append(CodeFolding.PLACEHOLDER)
            last = r.hideEnd
        }
        return sb.append(text, last, text.length).toString()
    }

    companion object {
        fun identity(text: String) = FoldView(text, emptyList(), emptySet(), emptyList())

        fun build(text: String, regions: List<FoldRegion>, folded: Set<Int>): FoldView {
            if (folded.isEmpty()) return FoldView(text, regions, folded, emptyList())
            val hidden = ArrayList<FoldRegion>()
            var lastEnd = -1
            for (r in regions) {
                if (r.headerLine !in folded || r.hideStart < lastEnd) continue
                hidden.add(r)
                lastEnd = r.hideEnd
            }
            return FoldView(text, regions, folded, hidden)
        }
    }
}

/**
 * Per-editor fold state. Detection reruns only when the text changes; a moved
 * caret opens any fold hiding it (typing, find, taps), while toggling a fold
 * does not reopen it.
 */
class FoldState {
    private var text: String? = null
    private var regions: List<FoldRegion> = emptyList()
    private var folded: Set<Int> = emptySet()
    private var lastSelection: Pair<Int, Int>? = null
    // The view handed out last. Moving the caret changes nothing it shows, so the same
    // object comes back: the editor then keeps its highlighting instead of redoing the
    // whole file on every arrow key or tap.
    private var view: FoldView? = null

    fun update(text: String, language: Language, selStart: Int, selEnd: Int, enabled: Boolean): FoldView {
        if (!enabled) {
            // Forget the text too, so turning folding back on detects the blocks again.
            this.text = null; regions = emptyList(); folded = emptySet(); lastSelection = selStart to selEnd
            return view?.takeIf { it.text === text && it.regions.isEmpty() } ?: FoldView.identity(text).also { view = it }
        }
        val old = this.text
        if (old != text) {
            val newRegions = CodeFolding.detect(text, language)
            folded = if (old == null) emptySet() else CodeFolding.remap(old, text, folded, regions, newRegions)
            regions = newRegions
            this.text = text
        }
        val sel = selStart to selEnd
        if (sel != lastSelection) {
            folded = CodeFolding.unfoldAt(folded, regions, selStart, selEnd)
            lastSelection = sel
        }
        view?.let { v -> if (v.text === text && v.regions === regions && v.folded == folded) return v }
        return FoldView.build(text, regions, folded).also { view = it }
    }

    fun toggle(headerLine: Int) {
        folded = if (headerLine in folded) folded - headerLine else folded + headerLine
    }
}
