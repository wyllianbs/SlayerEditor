package com.slayereditor.app.perf

import androidx.compose.ui.text.AnnotatedString
import com.slayereditor.app.data.Language
import com.slayereditor.app.engine.ProcScan
import com.slayereditor.app.engine.TerminalHub
import com.slayereditor.app.engine.TextCodec
import com.slayereditor.app.engine.AppStrings
import com.slayereditor.app.engine.lsp.LspManager
import com.slayereditor.app.engine.lsp.LspText
import com.slayereditor.app.testing.Perf
import com.slayereditor.app.testing.Privates
import com.slayereditor.app.ui.editor.BracketMatch
import com.slayereditor.app.ui.editor.CodeFolding
import com.slayereditor.app.ui.editor.EditOps
import com.slayereditor.app.ui.editor.FoldState
import com.slayereditor.app.ui.editor.Indentation
import com.slayereditor.app.ui.editor.SyntaxHighlighter
import com.slayereditor.app.ui.editor.UndoHistory
import com.slayereditor.app.ui.theme.ThemePreset
import com.slayereditor.app.ui.theme.getColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The editor does its work on the main thread, per keystroke and per caret move, so its
 * costs are budgeted on big files. Budgets are desktop-JVM milliseconds (see [Perf]): a
 * phone is several times slower, so a 16 ms frame there is roughly 3-5 ms here. Passing
 * checks allow about 10x today's idle time (a parallel build doubles it), so they catch
 * blow-ups such as an O(n²) or a runaway regex; the pending ones state the fix's target.
 */
class EditorPerformanceTest {
    // A hung tool or pipe fails the test instead of blocking the build.
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    @get:Rule val tmp = TemporaryFolder()

    private val highlighter = SyntaxHighlighter(getColors(ThemePreset.entries.first(), true))

    /** Realistic C source of about [chars] characters. */
    private fun cSource(chars: Int): String {
        val unit = """
            |/* Block comment with "quotes" and 'chars' { } */
            |#include <stdio.h>
            |// line comment (with a bracket
            |static int add_numbers(int a, int b) {
            |    const char *s = "string with \"escapes\" and braces { [ ( ";
            |    char c = '}';
            |    for (int i = 0; i < 10; i++) { if (a > b) { a -= b; } else { b -= a; } }
            |    return a + b;
            |}
            |
        """.trimMargin()
        return buildString { while (length < chars) append(unit) }
    }

    private fun pySource(chars: Int): String {
        val unit = """
            |class Shape:
            |    ""${'"'}A docstring with ( [ { ""${'"'}
            |    def area(self, w, h):
            |        if w > 0:
            |            return w * h  # comment (
            |        else:
            |            return [x for x in range(h) if x % 2 == 0]
            |
        """.trimMargin()
        return buildString { while (length < chars) append(unit) }
    }

    private fun AnnotatedString.styledChars() = spanStyles.sumOf { it.end - it.start }

    // ── Syntax highlighting (re-run on every edit) ──

    @Test
    fun highlightingABigFileStaysWithinBudget() {
        val text = cSource(SyntaxHighlighter.MAX_HIGHLIGHT_CHARS)
        Perf.assertWithin(120.0, "highlight 200k chars of C") { highlighter.highlight(text, Language.C) }
        assertTrue("highlighting must not silently fall back to plain text", highlighter.highlight(text, Language.C).spanStyles.size > 1000)
    }

    @Test
    fun pathologicalTokensNeitherCrashNorDropTheHighlighting() {
        // One string literal / comment / template filling the whole limit: the cases that
        // overflowed the regex stack before (blank editor).
        val cases = mapOf(
            Language.C to "int x = \"" + "a".repeat(SyntaxHighlighter.MAX_HIGHLIGHT_CHARS - 20) + "\";",
            Language.JAVASCRIPT to "const t = `" + "\\` ".repeat((SyntaxHighlighter.MAX_HIGHLIGHT_CHARS - 20) / 3) + "`;",
            Language.PYTHON to "s = \"\"\"" + "x\n".repeat((SyntaxHighlighter.MAX_HIGHLIGHT_CHARS - 20) / 2) + "\"\"\"",
            Language.CPP to "/*" + "*".repeat(SyntaxHighlighter.MAX_HIGHLIGHT_CHARS - 10),
        )
        for ((lang, text) in cases) {
            val styled = highlighter.highlight(text, lang).styledChars()
            assertTrue("$lang: a long token lost its highlighting ($styled styled chars)", styled > text.length / 2)
            Perf.assertWithin(50.0, "highlight one huge $lang token", warmup = 1, runs = 3) { highlighter.highlight(text, lang) }
        }
    }

    @Test
    fun movingTheCaretDoesNotRebuildTheHighlighting() {
        val text = cSource(100_000)
        val state = FoldState()
        val first = state.update(text, Language.C, 10, 10, enabled = true)
        val second = state.update(text, Language.C, 11, 11, enabled = true)
        assertSame("same text and folds: the view (and with it the highlighting) must be reused", first, second)
    }

    // ── Bracket matching (re-run on every caret move) ──

    @Test
    fun aCaretAwayFromBracketsCostsNothing() {
        val text = cSource(1_000_000)
        val caret = text.indexOf("return") + 2 // inside a word, no bracket around
        Perf.assertWithin(0.5, "bracket match, caret not on a bracket, 1 MB") { BracketMatch.match(text, caret, Language.C) }
    }

    @Test
    fun matchingABracketInABigFileStaysWithinBudget() {
        val text = cSource(1_000_000)
        val caret = text.indexOf("add_numbers(int") + "add_numbers(".length
        assertTrue(BracketMatch.match(text, caret, Language.C) != null)
        Perf.assertWithin(60.0, "bracket match on a bracket, 1 MB") { BracketMatch.match(text, caret, Language.C) }
    }

    // ── Code folding (re-run on every edit) ──

    @Test
    fun foldDetectionStaysWithinBudget() {
        val c = cSource(1_000_000)
        val py = pySource(1_000_000)
        Perf.assertWithin(60.0, "fold detection, 1 MB of C") { CodeFolding.detect(c, Language.C) }
        Perf.assertWithin(60.0, "fold detection, 1 MB of Python") { CodeFolding.detect(py, Language.PYTHON) }
        assertTrue(CodeFolding.detect(c, Language.C).size > 1000)
        // Folding by indentation (plain text, scripts): a staircase of ever deeper lines is
        // the worst case for a scan ahead from each line.
        val stairs = buildString { var d = 0; while (length < 1_000_000) { append(" ".repeat(d % 400)).append("x\n"); d++ } }
        Perf.assertWithin(60.0, "fold detection, 1 MB of indented text (staircase)") { CodeFolding.detect(stairs, Language.TEXT) }
    }

    // ── Diagnostics and completions ──

    @Test
    fun mappingManyDiagnosticsIsCheap() {
        val text = cSource(200_000)
        val lines = text.count { it == '\n' }
        Perf.assertWithin(5.0, "map 200 diagnostics (400 positions) in 200k chars") {
            for (k in 0 until 200) {
                val line = (k * 997) % lines
                LspText.positionToOffset(text, line, 2)
                LspText.positionToOffset(text, line, 8)
            }
        }
    }

    @Test
    fun parsingABigCompletionListIsCheap() {
        val text = cSource(200_000)
        val line = text.count { it == '\n' } - 2
        val items = JSONArray().apply {
            repeat(3000) { i ->
                put(JSONObject().put("label", "item$i").put("sortText", "%05d".format(i)).put("textEdit", JSONObject()
                    .put("newText", "item$i")
                    .put("range", JSONObject().put("start", JSONObject().put("line", line).put("character", 4))
                        .put("end", JSONObject().put("line", line).put("character", 6)))))
            }
        }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val manager = LspManager(scope, startProcess = { error("not started") })
            Perf.assertWithin(10.0, "parse 3000 completion items in 200k chars") {
                Privates.call(manager, "parseCompletions", items, text, "it")
            }
        } finally {
            scope.cancel()
        }
    }

    // ── Find, editing helpers, files ──

    @Test
    fun findingAllMatchesInABigFileStaysWithinBudget() {
        val text = cSource(1_000_000)
        @Suppress("UNCHECKED_CAST")
        val find = { q: String, cs: Boolean -> Privates.callStatic("com.slayereditor.app.ui.editor.FindReplaceBarKt", "findMatches", text, q, cs) as List<IntRange> }
        assertTrue(find("return", true).size > 1000)
        Perf.assertWithin(30.0, "find every 'a' (case-insensitive), 1 MB") { find("a", false) }
    }

    @Test
    fun perKeystrokeTextHelpersStayCheap() {
        val text = cSource(1_000_000)
        val edited = text.substring(0, 500_000) + "x" + text.substring(500_000)
        Perf.assertWithin(15.0, "insertedRange on 1 MB (every keystroke)") { EditOps.insertedRange(text, edited) }
        val tabbed = text.replace("    ", "\t")
        Perf.assertWithin(70.0, "expand + retab 1 MB (open / save)") { Indentation.retabLeading(Indentation.expandLeadingTabs(tabbed, 4), 4) }
        val bytes = text.toByteArray()
        Perf.assertWithin(15.0, "decode 1 MB as UTF-8 (open)") { TextCodec.decode(bytes) }
    }

    @Test
    fun undoHistoryStaysBoundedAndFast() {
        var now = 0L
        val history = UndoHistory(clock = { now })
        var text = cSource(100_000)
        Perf.assertWithin(800.0, "record 1000 separate edits of a 100k file", warmup = 0, runs = 1) {
            repeat(1000) {
                now += 5_000 // a pause: each edit is its own step
                val next = text + "x"
                history.record(UndoHistory.Entry(text, text.length, text.length), next)
                text = next
            }
        }
        // The history keeps at most 300 steps / 16M chars, whatever was typed.
        var steps = 0
        var current = UndoHistory.Entry(text, 0, 0)
        while (true) { current = history.undo(current) ?: break; steps++ }
        assertTrue("kept $steps steps", steps <= 300)
    }

    // ── Terminal ──

    @Test
    fun terminalHistoryStaysBoundedUnderAFlood() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        try {
            val hub = TerminalHub(scope, Privates.blank(AppStrings::class.java))
            val id = hub.open().id
            val chunk = "line of output 0123456789\n".repeat(40) // ~1 KB
            Perf.assertWithin(100.0, "append 10 MB of output in 1 KB chunks", warmup = 0, runs = 1) {
                repeat(10_000) { hub.append(id, chunk) }
            }
            val kept = hub.snapshot().histories.getValue(id).length
            assertTrue("history kept $kept chars", kept in 1..(256 * 1024 + chunk.length))
            hub.close(id)
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun scanningForInstallsIsCheap() {
        val proc = tmp.newFolder("proc")
        repeat(3000) { pid ->
            File(proc, "${pid + 100}").apply {
                mkdirs()
                File(this, "stat").writeText("${pid + 100} (bash) S 1 ${pid + 100} ${pid + 100} 0 -1\n")
                File(this, "cmdline").writeBytes("bash\u0000-l\u0000".toByteArray())
            }
        }
        File(proc, "self").mkdirs()
        Perf.assertWithin(400.0, "ProcScan over 3000 processes (every 2 s)", warmup = 1, runs = 3) {
            ProcScan.groupsRun(setOf(2500), proc = proc)
        }
        assertEquals(false, ProcScan.groupsRun(setOf(2500), proc = proc))
    }
}
