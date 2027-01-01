package com.slayereditor.app.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RunSourcesTest {

    @Test fun multiFileExtensions() {
        assertTrue(RunSources.isMultiFile("c"))
        assertTrue(RunSources.isMultiFile("cpp"))
        assertTrue(RunSources.isMultiFile("go"))
        assertTrue(RunSources.isMultiFile("java"))
        assertTrue(RunSources.isMultiFile("CPP"))
        assertFalse(RunSources.isMultiFile("rs"))
        assertFalse(RunSources.isMultiFile("py"))
        assertFalse(RunSources.isMultiFile("js"))
    }

    // ── resolveNames (caller already filters dirNames to the right extension) ──

    @Test fun noGroupUsesTheFolderFiles() {
        val names = RunSources.resolveNames(listOf("main.c", "soma.c"), null)
        assertEquals(listOf("main.c", "soma.c"), names)
    }

    @Test fun groupWinsWhenPresent() {
        val names = RunSources.resolveNames(listOf("main.c", "a.c"), listOf("/p/main.c", "/other/a.c"))
        assertEquals(listOf("/p/main.c", "/other/a.c"), names)
    }

    @Test fun deduplicates() {
        assertEquals(listOf("a.c", "b.c"), RunSources.resolveNames(listOf("a.c", "a.c", "b.c"), null))
    }

    // ── command ──

    @Test fun cCommandLinksAllAndRuns() {
        val cmd = RunSources.command("c", "gcc", "-Wall", "'/root/p'", listOf("'main.c'", "'soma.c'"))
        assertEquals("cd '/root/p' && gcc -Wall 'main.c' 'soma.c' -o /tmp/slayer_out && /tmp/slayer_out", cmd)
    }

    @Test fun cppCommandUsesTheTool() {
        val cmd = RunSources.command("cpp", "g++", "", "'/d'", listOf("'a.cpp'"))
        assertEquals("cd '/d' && g++ 'a.cpp' -o /tmp/slayer_out && /tmp/slayer_out", cmd)
    }

    @Test fun goUsesGoRunNoBinary() {
        val cmd = RunSources.command("go", "go run", "", "'/d'", listOf("'main.go'", "'util.go'"))
        assertEquals("cd '/d' && go run 'main.go' 'util.go'", cmd)
    }

    @Test fun javaCompilesThenRunsMain() {
        val cmd = RunSources.command("java", "java", "", "'/d'", listOf("'main.java'", "'Soma.java'"))
        assertEquals("cd '/d' && javac 'main.java' 'Soma.java' && java Main", cmd)
    }

    @Test fun eachTerminalTabBuildsItsOwnBinary() {
        assertEquals("/tmp/slayer_out", RunSources.outputPath(null))
        assertEquals("/tmp/slayer_out_3", RunSources.outputPath(3))
        val cmd = RunSources.command("c", "gcc", "", "'/d'", listOf("'a.c'"), RunSources.outputPath(3))
        assertEquals("cd '/d' && gcc 'a.c' -o /tmp/slayer_out_3 && /tmp/slayer_out_3", cmd)
    }
}

