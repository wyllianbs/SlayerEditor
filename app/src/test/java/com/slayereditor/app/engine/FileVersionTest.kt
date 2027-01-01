package com.slayereditor.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FileVersionTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun theContentCountsNotTheTime() {
        val f = tmp.newFile("a.c").apply { writeText("int a;\n") }
        val v = FileVersion.of(f)
        assertEquals(v, FileVersion.of("int a;\n".toByteArray()))
        f.setLastModified(1_000_000_000_000)
        assertTrue("touched", FileVersion.matches(f, v))
        f.writeText("int b;\n") // same size
        assertFalse("changed", FileVersion.matches(f, v))
        f.writeText("int a;\n")
        assertTrue("changed back", FileVersion.matches(f, v))
        assertNotEquals(v, FileVersion.of(ByteArray(0)))
    }

    @Test
    fun anUnknownVersionNeverMatches() {
        val f = tmp.newFile("empty")
        assertFalse(FileVersion.matches(f, ""))
        assertFalse(FileVersion.matches(f, "0:"))
        assertTrue(FileVersion.matches(f, FileVersion.of(f)))
    }
}
