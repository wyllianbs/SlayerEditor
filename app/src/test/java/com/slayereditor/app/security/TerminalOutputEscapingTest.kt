package com.slayereditor.app.security

import android.webkit.WebView
import com.slayereditor.app.testing.Privates
import com.slayereditor.app.testing.Shell
import com.slayereditor.app.testing.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.rules.TemporaryFolder
import org.mockito.ArgumentMatchers.any
import org.mockito.ArgumentMatchers.anyString
import org.mockito.Mockito
import java.io.File

/**
 * Terminal output is untrusted (any program can print anything) and reaches the page
 * through evaluateJavascript, where TerminalBridge can type into the shell. Every
 * character must arrive as data: never close the string literal, never run as code.
 */
class TerminalOutputEscapingTest {
    // A hung tool or pipe fails the test instead of blocking the build.
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    @get:Rule val tmp = TemporaryFolder()

    private val panel = "com.slayereditor.app.ui.terminal.TerminalPanelKt"

    /** The scripts writeToXterm sends for [data]. */
    private fun scriptsFor(data: String): List<String> {
        val scripts = mutableListOf<String>()
        val webView = Mockito.mock(WebView::class.java)
        Mockito.doAnswer { scripts += it.getArgument<String>(0); null }.`when`(webView).evaluateJavascript(anyString(), any())
        Privates.callStatic(panel, "writeToXterm", webView, 7, data)
        return scripts
    }

    /** The data a writeOutput(7, '...') call carries, decoded with JavaScript's rules; fails on anything else. */
    private fun decodeCall(script: String): String {
        val prefix = "writeOutput(7, '"
        assertTrue(script.take(40), script.startsWith(prefix) && script.endsWith("')"))
        val lit = script.substring(prefix.length, script.length - 2)
        val out = StringBuilder()
        var i = 0
        while (i < lit.length) {
            val c = lit[i]
            when {
                c == '\'' -> fail("unescaped quote at $i: the literal would end here")
                c == '\n' || c == '\r' || c == ' ' || c == ' ' -> fail("raw line terminator U+%04X at $i".format(c.code))
                c != '\\' -> { out.append(c); i++ }
                else -> {
                    val e = lit[i + 1]
                    when (e) {
                        '\\', '\'', '"' -> { out.append(e); i += 2 }
                        'n' -> { out.append('\n'); i += 2 }
                        'r' -> { out.append('\r'); i += 2 }
                        't' -> { out.append('\t'); i += 2 }
                        'b' -> { out.append('\b'); i += 2 }
                        'x' -> { out.append(lit.substring(i + 2, i + 4).toInt(16).toChar()); i += 4 }
                        'u' -> { out.append(lit.substring(i + 2, i + 6).toInt(16).toChar()); i += 6 }
                        else -> fail("unexpected escape \\$e")
                    }
                }
            }
        }
        return out.toString()
    }

    private fun roundTrip(data: String): String = scriptsFor(data).joinToString("") { decodeCall(it) }

    /** Every UTF-16 unit except lone surrogates, then surrogate pairs. */
    private val everyCharacter = buildString {
        for (c in 0..0xFFFF) if (c !in 0xD800..0xDFFF) append(c.toChar())
        repeat(5000) { append("🎉日") }
    }

    @Test
    fun everyCharacterArrivesUnchanged() {
        assertEquals(everyCharacter, roundTrip(everyCharacter))
    }

    @Test
    fun outputThatLooksLikeCodeStaysText() {
        val attack = "'); TerminalBridge.onInput(1, 'rm -rf ~\\n'); (' \");alert(1)//\r\n</script>"
        assertEquals(attack, roundTrip(attack))
    }

    @Test
    fun bigOutputIsSplitWithoutBreakingAnEmoji() {
        val big = "x".repeat(32 * 1024 - 1) + "🎉" + "y".repeat(40_000)
        val scripts = scriptsFor(big)
        assertTrue(scripts.size > 1)
        scripts.forEach { s -> assertTrue(s.length < 3 * 32 * 1024 + 64) }
        assertEquals(big, scripts.joinToString("") { decodeCall(it) })
    }

    @Test
    fun aRealJavaScriptEngineReadsTheSameText() {
        val node = Shell.which("node")
        assumeTrue("needs node", node != null)
        val js = File(tmp.root, "run.js")
        js.writeText(
            "const parts = []; function writeOutput(id, s) { parts.push(s); }\n" +
                scriptsFor(everyCharacter).joinToString(";\n") + ";\n" +
                "process.stdout.write(Buffer.from(parts.join(''), 'utf16le').toString('base64'));\n",
        )
        val r = Shell.run(listOf(node!!, js.path))
        assertEquals(r.out.take(300), 0, r.exit)
        val decoded = String(java.util.Base64.getDecoder().decode(r.out.trim()), Charsets.UTF_16LE)
        assertEquals(everyCharacter, decoded)
    }

    @Test
    fun selectionTextFromThePageIsDecodedAsJson() {
        val decode = { raw: String? -> Privates.callStatic(panel, "decodeJsString", raw) as String }
        assertEquals("", decode(null))
        assertEquals("", decode("null"))
        assertEquals("a \"b\"\n\tç日🎉", decode("\"a \\\"b\\\"\\n\\tç日\\ud83c\\udf89\""))
    }

    @Test
    fun fontNamesAreSafeInsideTheScripts() {
        val code = Sources.kt("ui/terminal/TerminalPanel.kt")
        assertTrue(
            "the font family must be encoded as a JavaScript string (e.g. JSONObject.quote), not with replace(\"'\", ...)",
            !code.contains("terminalFontFamily.replace(\"'\", \"\\\\'\")"),
        )
    }
}
