package com.slayereditor.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class FileOpsTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun deleteNeverFollowsLinks() {
        val outside = tmp.newFolder("outside")
        File(outside, "keep.txt").writeText("x")
        val project = tmp.newFolder("project")
        File(project, "main.c").writeText("int main(){}")
        Files.createSymbolicLink(File(project, "link").toPath(), outside.toPath())

        assertTrue(FileOps.deleteTreeNoFollow(project))
        assertFalse(project.exists())
        assertTrue(File(outside, "keep.txt").exists())
    }

    @Test fun validNames() {
        assertTrue(FileOps.isValidName("main.c"))
        assertFalse(FileOps.isValidName(""))
        assertFalse(FileOps.isValidName(".."))
        assertFalse(FileOps.isValidName("."))
        assertFalse(FileOps.isValidName("a/b"))
    }

    @Test fun moveIntoEmptyTarget() {
        val src = tmp.newFolder("src")
        File(src, "a.c").writeText("a")
        val dst = File(tmp.root, "new/SlayerEditor")
        assertTrue(FileOps.moveMerging(src, dst))
        assertEquals("a", File(dst, "a.c").readText())
        assertFalse(src.exists())
    }

    @Test fun mergeKeepsBothSidesOfAClash() {
        val src = tmp.newFolder("old")
        File(src, "same.txt").writeText("old")
        File(src, "only-old.txt").writeText("o")
        val dst = tmp.newFolder("cur")
        File(dst, "same.txt").writeText("new")

        assertTrue(FileOps.moveMerging(src, dst))
        assertEquals("new", File(dst, "same.txt").readText())
        assertEquals("old", File(dst, "same.txt.before-reset").readText())
        assertEquals("o", File(dst, "only-old.txt").readText())
        assertFalse(src.exists())
    }
}
