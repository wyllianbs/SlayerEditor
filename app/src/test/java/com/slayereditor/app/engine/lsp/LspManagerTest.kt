package com.slayereditor.app.engine.lsp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * Talks to real language servers installed on the host (skipped when absent).
 * On the device the same code runs the servers inside proot.
 */
class LspManagerTest {
    private lateinit var scope: CoroutineScope
    private lateinit var manager: LspManager
    private lateinit var root: File

    @Before
    fun setUp() {
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        manager = LspManager(scope, startProcess = { cmd ->
            ProcessBuilder("bash", "-lc", "exec $cmd").start()
        }, log = { println("[lsp] $it") })
        root = Files.createTempDirectory("slayer-lsp").toFile()
    }

    @After
    fun tearDown() {
        runBlocking { manager.stopAll() }
        scope.cancel()
        root.deleteRecursively()
    }

    private fun installed(binary: String) =
        ProcessBuilder("bash", "-lc", "command -v $binary").start().waitFor() == 0

    private fun awaitDiagnostics(uri: String, predicate: (List<LspDiagnostic>) -> Boolean) = runBlocking {
        withTimeout(60_000) {
            // The merged view, as the editor reads it (raw entries are keyed "server|uri").
            manager.mergedDiagnostics.first { map -> map[LspText.normalizeUri(uri)]?.let(predicate) == true }
        }[LspText.normalizeUri(uri)]!!
    }

    @Test
    fun clangdReportsErrorsAndCompletes() {
        assumeTrue(installed("clangd"))
        val spec = LspServerSpec("C", "clangd --header-insertion=never", "clangd", "", fallbackFlags = listOf("-std=c23", "-Wall"))
        val uri = LspText.uriForPath("${root.path}/main.c")
        val broken = "#include <stdio.h>\nint main(void) {\n    int x = \"text\";\n    undefined_fn();\n    return 0;\n}\n"
        runBlocking { manager.sync(spec, root.path, uri, "c", broken) }

        val diags = awaitDiagnostics(uri) { it.isNotEmpty() }
        println("clangd diagnostics: " + diags.map { "${it.startLine}:${it.startChar} s${it.severity} ${it.message}" })
        assertTrue(diags.any { it.startLine == 3 && it.severity == 1 }) // undefined_fn: error on line 4
        assertTrue(diags.any { it.startLine == 2 })                     // int x = "text": line 3

        // Fixing the code clears the diagnostics (didChange).
        val fixed = "#include <stdio.h>\nint main(void) {\n    printf(\"hi\\n\");\n    return 0;\n}\n"
        runBlocking { manager.sync(spec, root.path, uri, "c", fixed) }
        awaitDiagnostics(uri) { it.isEmpty() }

        val partial = "#include <stdio.h>\nint main(void) {\n    pri\n}\n"
        val offset = partial.indexOf("pri") + 3
        val items = runBlocking { manager.completion("C", uri, "c", partial, offset) }
        println("clangd completion (${items.size}): " + items.take(8).map { "${it.label} -> '${it.insertText}' @${it.replaceStart}" })
        assertTrue(items.any { it.insertText.startsWith("printf") })
        assertEquals(partial.indexOf("pri"), items.first { it.insertText.startsWith("printf") }.replaceStart)
    }

    @Test
    fun pylspReportsErrorsAndCompletes() {
        assumeTrue(installed("pylsp"))
        val spec = LspServerSpec("PYTHON", "pylsp", "pylsp", "")
        val uri = LspText.uriForPath("${root.path}/app com espaço.py")
        val text = "import os\n\ndef soma(a, b):\n    return a + b\n\nprint(undefined_name)\n"
        runBlocking { manager.sync(spec, root.path, uri, "python", text) }

        val diags = awaitDiagnostics(uri) { list -> list.any { "undefined_name" in it.message } }
        println("pylsp diagnostics: " + diags.map { "${it.startLine}:${it.startChar} s${it.severity} ${it.message}" })
        assertTrue(diags.any { it.startLine == 5 && "undefined_name" in it.message })

        val partial = "import os\nos.pa"
        val items = runBlocking { manager.completion("PYTHON", uri, "python", partial, partial.length) }
        println("pylsp completion: " + items.take(5).map { it.label })
        assertTrue(items.any { it.insertText.startsWith("path") })
    }

    @Test
    fun positionsRoundTrip() {
        val text = "ab\nçã日本\n\nend"
        for (offset in 0..text.length) {
            val (line, ch) = LspText.offsetToPosition(text, offset)
            assertEquals(offset, LspText.positionToOffset(text, line, ch))
        }
        assertEquals("file:///root/Slayer%20Editor/a%2Bb.py", LspText.uriForPath("/root/Slayer Editor/a+b.py"))
        assertEquals("/root/Slayer Editor/a+b.py", LspText.normalizeUri("/root/Slayer%20Editor/a%2Bb.py"))
    }
}
