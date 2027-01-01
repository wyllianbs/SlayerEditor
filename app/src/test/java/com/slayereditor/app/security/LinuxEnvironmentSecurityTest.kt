package com.slayereditor.app.security

import com.slayereditor.app.engine.AppStrings
import com.slayereditor.app.engine.LinuxEnvironmentManager
import com.slayereditor.app.testing.Fakes
import com.slayereditor.app.testing.Privates
import com.slayereditor.app.testing.Sources
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.archivers.tar.TarConstants
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.tukaani.xz.LZMA2Options
import org.tukaani.xz.XZOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files

/**
 * The Debian image is unpacked by the app itself, so the extractor is the security
 * boundary for whatever a (verified) image contains: nothing may land outside the
 * rootfs, links must stay links, and the folders kept across a reinstall must be the
 * user's, never the root or something outside Debian.
 */
class LinuxEnvironmentSecurityTest {
    @get:Rule val tmp = TemporaryFolder()

    private lateinit var env: Fakes.Env
    private lateinit var linux: LinuxEnvironmentManager
    private lateinit var outside: File

    @Before
    fun setUp() {
        env = Fakes.Env(tmp.newFolder())
        linux = LinuxEnvironmentManager(env.app, AppStrings(env.app) { "system" })
        env.rootfs.mkdirs()
        outside = File(env.base, "outside").apply { mkdirs() }
    }

    // ── Archive extraction ──

    private fun extract(build: TarArchiveOutputStream.() -> Unit) {
        val tarball = File(env.base, "image.tar.xz")
        XZOutputStream(FileOutputStream(tarball), LZMA2Options()).use { xz ->
            TarArchiveOutputStream(xz).use { tar ->
                tar.setLongFileMode(TarArchiveOutputStream.LONGFILE_POSIX)
                tar.build()
            }
        }
        Privates.call(linux, "extractTarXzJava", tarball, env.rootfs, { _: String -> })
    }

    private fun TarArchiveOutputStream.file(entry: TarArchiveEntry, content: String) {
        val bytes = content.toByteArray()
        entry.size = bytes.size.toLong()
        putArchiveEntry(entry)
        write(bytes)
        closeArchiveEntry()
    }

    private fun TarArchiveOutputStream.file(name: String, content: String, mode: Int = "644".toInt(8)) =
        file(TarArchiveEntry(name).also { it.mode = mode }, content)

    private fun TarArchiveOutputStream.link(name: String, target: String, kind: Byte) {
        val e = TarArchiveEntry(name, kind)
        e.linkName = target
        putArchiveEntry(e)
        closeArchiveEntry()
    }

    /** Files named [name] anywhere under the test folder but outside the rootfs. */
    private fun escaped(name: String) = env.base.walkTopDown()
        .filter { it.name == name && !it.canonicalPath.startsWith(env.rootfs.canonicalPath + File.separator) }.toList()

    @Test
    fun entriesThatClimbOutOfTheRootfsAreSkipped() {
        extract {
            file("../../../outside/escape1.txt", "x")
            file("usr/../../../../outside/escape2.txt", "x")
            file("etc/ok.txt", "ok")
        }
        assertEquals(emptyList<File>(), escaped("escape1.txt") + escaped("escape2.txt"))
        assertEquals("ok", File(env.rootfs, "etc/ok.txt").readText())
    }

    @Test
    fun absoluteEntryNamesStayInsideTheRootfs() {
        extract { file(TarArchiveEntry("/etc/abs.txt", true), "abs") }
        assertEquals("abs", File(env.rootfs, "etc/abs.txt").readText())
        assertEquals(emptyList<File>(), escaped("abs.txt"))
    }

    @Test
    fun aSymlinkInTheImageCannotBeUsedToWriteOutside() {
        extract {
            link("abslink", outside.absolutePath, TarConstants.LF_SYMLINK)
            file("abslink/pwned1.txt", "x")
            link("rellink", "../../../outside", TarConstants.LF_SYMLINK)
            file("rellink/pwned2.txt", "x")
        }
        assertFalse(File(outside, "pwned1.txt").exists())
        assertFalse(File(outside, "pwned2.txt").exists())
    }

    @Test
    fun symlinksAreCreatedAsLinksNeverFollowed() {
        extract {
            file("usr/bin/mawk", "#!/bin/sh\n", "755".toInt(8))
            link("usr/bin/awk", "mawk", TarConstants.LF_SYMLINK)
        }
        val awk = File(env.rootfs, "usr/bin/awk").toPath()
        assertTrue(Files.isSymbolicLink(awk))
        assertEquals("mawk", Files.readSymbolicLink(awk).toString())
    }

    @Test
    fun executableBitIsKeptAndNothingElseIsMadeExecutable() {
        extract {
            file("usr/bin/tool", "#!/bin/sh\n", "755".toInt(8))
            file("etc/config", "a=1\n", "644".toInt(8))
        }
        assertTrue(File(env.rootfs, "usr/bin/tool").canExecute())
        assertFalse(File(env.rootfs, "etc/config").canExecute())
    }

    @Test
    fun devicesAndFifosBecomePlainEmptyFiles() {
        extract { link("dev/fifo0", "", TarConstants.LF_FIFO) }
        val f = File(env.rootfs, "dev/fifo0").toPath()
        assertTrue(Files.isRegularFile(f))
        assertEquals(0L, Files.size(f))
    }

    @Test
    fun aHardLinkCannotCopyAFileFromOutsideTheRootfs() {
        File(outside, "secret.txt").writeText("SECRET")
        extract { link("stolen.txt", "../../../outside/secret.txt", TarConstants.LF_LINK) }
        assertFalse("a file from outside Debian was copied into it", File(env.rootfs, "stolen.txt").exists())
    }

    @Test
    fun aHardLinkedProgramStaysExecutable() {
        extract {
            file("usr/bin/perl", "#!/bin/sh\n", "755".toInt(8))
            link("usr/bin/perl5.40", "usr/bin/perl", TarConstants.LF_LINK)
        }
        assertTrue(File(env.rootfs, "usr/bin/perl5.40").canExecute())
    }

    // ── Folders kept across a reinstall ──

    private fun preserve(vararg keep: String) = Privates.call(linux, "preserve", keep.toList())

    @Test
    fun theRootAndPathsOutsideDebianAreNeverMovedAside() {
        File(env.rootfs, "usr/bin").mkdirs()
        File(outside, "mine.txt").writeText("mine")
        Files.createSymbolicLink(File(env.rootfs, "root").apply { mkdirs() }.toPath().resolve("link"), outside.toPath())
        preserve("/", "/root/../..", "../outside", "relative", "/root/link")
        assertTrue(File(env.rootfs, "usr/bin").isDirectory)
        assertEquals("mine", File(outside, "mine.txt").readText())
        assertFalse(File(env.linux, "preserved").exists())
    }

    @Test
    fun keptProjectsComeBackIntoTheNewSystem() {
        File(env.rootfs, "root/SlayerEditor").mkdirs()
        File(env.rootfs, "root/SlayerEditor/a.c").writeText("old project")
        preserve("/root/SlayerEditor", "/root/SlayerEditor/sub") // nested: kept once
        assertFalse(File(env.rootfs, "root/SlayerEditor").exists())
        // A new image arrives with its own SlayerEditor folder.
        File(env.rootfs, "root/SlayerEditor").mkdirs()
        File(env.rootfs, "root/SlayerEditor/new.c").writeText("new")
        Privates.call(linux, "restorePreserved")
        assertEquals("old project", File(env.rootfs, "root/SlayerEditor/a.c").readText())
        assertEquals("new", File(env.rootfs, "root/SlayerEditor/new.c").readText())
        assertFalse(File(env.linux, "preserved").exists())
    }

    @Test
    fun aSystemFolderIsNeverKeptAsAProject() {
        File(env.rootfs, "usr/bin").mkdirs()
        File(env.rootfs, "usr/bin/gcc").writeText("old gcc")
        preserve("/usr")
        assertTrue("/usr was moved out of the system being reinstalled", File(env.rootfs, "usr/bin/gcc").exists())
    }

    // ── What the app writes into Debian ──

    @Test
    fun aptSourcesAlwaysCheckTheDebianSignatures() {
        linux.resetConfigs()
        val sources = File(env.rootfs, "etc/apt/sources.list.d/debian.sources").readText()
        val stanzas = sources.trim().split(Regex("\n\\s*\n"))
        assertEquals(3, stanzas.size)
        stanzas.forEach { s ->
            assertTrue(s, "Signed-By: /usr/share/keyrings/debian-archive-keyring.gpg" in s)
            assertFalse(s, Regex("trusted\\s*[:=]\\s*yes|allow-insecure|allow-weak", RegexOption.IGNORE_CASE).containsMatchIn(s))
        }
    }

    @Test
    fun theGuardIsInstalledOnceAndFollowsTheSetting() {
        linux.resetConfigs()
        File(env.linux, ".debian_installed_v4").writeText("") // isInstalled() for the guard
        linux.installShellGuard(enabled = true, blockedMessage = "blocked!")
        linux.installShellGuard(enabled = true, blockedMessage = "blocked!")
        val slayer = File(env.rootfs, "etc/slayer")
        assertEquals(File(Sources.assets, "slayer_guard.sh").readText(), File(slayer, "guard.sh").readText())
        assertEquals("blocked!", File(slayer, "blocked_message").readText())
        assertTrue(File(slayer, "guard_enabled").exists())
        val bashrc = File(env.rootfs, "root/.bashrc").readText()
        assertEquals(1, Regex("\\. /etc/slayer/guard\\.sh").findAll(bashrc).count())
        linux.setShellGuardEnabled(false)
        assertFalse(File(slayer, "guard_enabled").exists())
    }

    private fun prootArgs(): List<String> {
        @Suppress("UNCHECKED_CAST")
        val args = Privates.call(linux, "prootCommand", arrayOf("/bin/true")) as Array<String>
        return args.toList()
    }

    @Test
    fun theDebianSystemItselfIsHiddenUnderSdcard() {
        val args = prootArgs()
        val binds = args.zipWithNext().filter { it.first == "-b" }.map { it.second }
        assertTrue(binds.toString(), "${env.files.absolutePath}:/sdcard" in binds)
        assertTrue(binds.toString(), binds.any { it.endsWith(":/sdcard/linux") && it.startsWith(env.cache.absolutePath) })
        assertTrue("the mask folder is empty", File(env.cache, "proot-empty").list().isNullOrEmpty())
    }

    @Test
    fun appInternalsAreNotExposedUnderSdcard() {
        val binds = prootArgs().zipWithNext().filter { it.first == "-b" }.map { it.second }
        for (internal in listOf("session", "diagnostics")) {
            assertTrue("/sdcard/$internal is exposed", binds.any { it.endsWith(":/sdcard/$internal") })
        }
    }
}
