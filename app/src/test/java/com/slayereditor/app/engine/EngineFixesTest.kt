package com.slayereditor.app.engine

import com.slayereditor.app.engine.lsp.LspText
import com.slayereditor.app.testing.Shell
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

/** Path rules, atomic saving and position mapping added in 4.0.4. */
class EngineFixesTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test
    fun prootPathsAreNormalizedAndCannotClimbOut() {
        assertEquals("/root/b", FileOps.normalizeProotPath("/root/a/../b/"))
        assertEquals("/", FileOps.normalizeProotPath("/root/.."))
        assertNull(FileOps.normalizeProotPath("/root/../.."))
        assertNull(FileOps.normalizeProotPath("relative/x"))
    }

    @Test
    fun projectFoldersAreTheUsersOwn() {
        assertEquals("/root/SlayerEditor", FileOps.projectDirOrNull(" /root/SlayerEditor/ "))
        assertEquals("/home/ana/code", FileOps.projectDirOrNull("/home/ana/./code"))
        assertEquals("/opt/projects", FileOps.projectDirOrNull("/opt/projects"))
        for (bad in listOf("/", "/usr", "/etc/x", "/tmp", "/sdcard/a", "../x", "/root/../..", "/proc/1")) {
            assertNull(bad, FileOps.projectDirOrNull(bad))
        }
    }

    @Test
    fun savingReplacesTheFileInOneStepAndKeepsItsMode() {
        val f = tmp.newFile("run.sh").apply { writeText("old"); setExecutable(true) }
        TextCodec.write(f, "echo new\n", null)
        assertEquals("echo new\n", f.readText())
        assertTrue("an executable script stays executable", f.canExecute())
        assertTrue("no temporary file is left", tmp.root.list()!!.none { it.endsWith(".saving") })
    }

    @Test
    fun savingThroughALinkKeepsTheLink() {
        val target = tmp.newFile("real.c").apply { writeText("a") }
        val link = File(tmp.root, "link.c").toPath().also { Files.createSymbolicLink(it, target.toPath()) }
        TextCodec.write(link.toFile(), "b", null)
        assertTrue(Files.isSymbolicLink(link))
        assertEquals("b", target.readText())
    }

    @Test
    fun aReadOnlyFileIsNotReplaced() {
        assumeFalse("root ignores file permissions", Shell.isRoot)
        val f = tmp.newFile("ro.c").apply { writeText("keep"); setWritable(false) }
        val failed = runCatching { TextCodec.write(f, "lost", null) }.isFailure
        assertTrue(failed)
        assertEquals("keep", f.readText())
    }

    @Test
    fun positionsMapBothWaysWithTheLineIndex() {
        val text = "ab\nçã日本\n\nend"
        for (offset in 0..text.length) {
            val (line, ch) = LspText.offsetToPosition(text, offset)
            assertEquals(offset, LspText.positionToOffset(text, line, ch))
        }
        // Another text (even an equal copy) gets its own index.
        val other = "x\n".repeat(3)
        assertEquals(4, LspText.positionToOffset(other, 2, 0))
        assertEquals(other.length, LspText.positionToOffset(other, 9, 0))
        assertEquals(1, LspText.positionToOffset(other, 0, 99)) // clamped to the line end
    }

    @Test
    fun aFullDiskDoesNotCrashTheFlagsOfAnInstall() {
        // Both run where nothing catches an I/O error (a coroutine watching the terminal, a
        // collector started with the app). A plain file in the way fails like a full disk.
        val env = com.slayereditor.app.testing.Fakes.Env(tmp.newFolder()).markDebianInstalled()
        val linux = LinuxEnvironmentManager(env.app, org.mockito.Mockito.mock(AppStrings::class.java))
        File(env.rootfs, "etc").apply { deleteRecursively(); writeText("not a folder") }
        linux.setShellGuardEnabled(true)
        val flag = File(env.linux, ".packages_installed_v1")
        assertTrue(flag.delete())
        env.linux.setWritable(false)
        try { linux.markPackagesInstalled() } finally { env.linux.setWritable(true) }
        assumeFalse("root ignores file permissions", Shell.isRoot)
        assertTrue("the packages are offered again", !flag.exists())
    }
}
