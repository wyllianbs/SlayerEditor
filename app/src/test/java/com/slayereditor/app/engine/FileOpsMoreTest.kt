package com.slayereditor.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class FileOpsMoreTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun freeNameNeverReturnsATakenName() {
        val dir = tmp.newFolder("p")
        assertEquals("main.c", FileOps.freeName(dir, "main.c"))
        File(dir, "main.c").writeText("old")
        File(dir, "main-2.c").writeText("old")
        assertEquals("main-3.c", FileOps.freeName(dir, "main.c"))
        File(dir, "Makefile").writeText("")
        assertEquals("Makefile-2", FileOps.freeName(dir, "Makefile"))
        File(dir, ".bashrc").writeText("")
        assertEquals(".bashrc-2", FileOps.freeName(dir, ".bashrc"))
    }

    @Test fun copyKeepsLinksAsLinks() {
        val outside = tmp.newFolder("outside")
        File(outside, "big.bin").writeText("x".repeat(1000))
        val src = tmp.newFolder("src")
        File(src, "a.txt").writeText("a")
        File(src, "sub").mkdirs()
        File(src, "sub/b.txt").writeText("b")
        Files.createSymbolicLink(File(src, "link").toPath(), outside.toPath())
        val dst = File(tmp.root, "dst")
        assertTrue(FileOps.copyTreeNoFollow(src, dst))
        assertEquals("a", File(dst, "a.txt").readText())
        assertEquals("b", File(dst, "sub/b.txt").readText())
        assertTrue(Files.isSymbolicLink(File(dst, "link").toPath()))
        // The link itself, not a copy of what it points to.
        assertFalse(Files.isDirectory(File(dst, "link").toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS))
        assertEquals(outside.toPath(), Files.readSymbolicLink(File(dst, "link").toPath()))
    }
}
