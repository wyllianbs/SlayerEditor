package com.slayereditor.app

import com.slayereditor.app.testing.InMemoryPrefs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * Play Console, 4.0.7: FileNotFoundException in CrashGuard.writeReport. The freeze watchdog
 * wrote its report on a thread with nothing to catch an I/O error, so a report that could
 * not be written (full disk, unusable folder) closed the app over a freeze it might survive.
 */
class FailureLogTest {
    @get:Rule val tmp = TemporaryFolder()
    private val prefs = InMemoryPrefs()
    private lateinit var dir: File

    @Before fun setUp() { dir = File(tmp.root, "diagnostics") }

    private fun log(at: File = dir) = FailureLog(prefs, at)

    /** A folder that can never exist: its parent is a plain file (like a full disk, nothing can be created). */
    private fun impossibleDir() = File(tmp.newFile("a-file"), "diagnostics")

    @Test
    fun aRecordedFailureIsSeenByTheNextRunOnce() {
        log().record("hang") { "stack" }
        val start = log().startRun()
        assertEquals(1, start.streak)
        assertTrue(start.report!!.name.startsWith("hang-"))
        assertEquals("stack", start.report!!.readText())
        assertEquals("the run after a good one starts normally", 0, log().startRun().streak)
    }

    @Test
    fun aReportThatCannotBeWrittenNeverThrowsAndStillCounts() {
        val log = log(impossibleDir())
        log.record("hang") { "stack" }
        val start = log(impossibleDirAgain()).startRun()
        assertEquals("recovery still opens", 1, start.streak)
        assertNull(start.report)
    }

    private fun impossibleDirAgain() = File(File(tmp.root, "a-file"), "diagnostics")

    @Test
    fun aFailedReportDoesNotOfferAnOlderOne() {
        log().record("crash") { "old crash" }
        log().startRun()
        log(impossibleDir()).record("hang") { "lost" }
        assertNull("the old report is about another failure", log().startRun().report)
        assertEquals("but About still finds it", "old crash", log().latest()!!.readText())
    }

    @Test
    fun aTextThatCannotBeBuiltStillFlagsTheExit() {
        log().record("crash") { throw OutOfMemoryError("no room for the stack") }
        val start = log().startRun()
        assertEquals(1, start.streak)
        assertNull(start.report)
    }

    @Test
    fun theFolderIsRecreatedWhenItIsGoneOrIsAFile() {
        val log = log()
        log.record("hang") { "1" }
        assertTrue(dir.deleteRecursively())
        log.record("hang") { "2" }
        assertEquals("2", log.latest()!!.readText())
        assertTrue(dir.deleteRecursively())
        dir.writeText("not a folder")
        log.record("hang") { "3" }
        assertEquals("3", log.latest()!!.readText())
    }

    @Test
    fun aFreezeThatEndsIsNotABadExit() {
        val log = log()
        log.record("hang") { "stack" }
        log.recovered()
        val start = log().startRun()
        assertEquals(0, start.streak)
        assertNull(start.report)
    }

    @Test
    fun failuresInARowAddUpUntilTheAppIsHealthy() {
        repeat(2) { log().record("crash") { "x" }; assertEquals(it + 1, log().startRun().streak) }
        log().healthy()
        log().record("crash") { "x" }
        assertEquals(1, log().startRun().streak)
    }

    @Test
    fun aFlagFromAnOlderVersionStillFindsItsReport() {
        dir.mkdirs()
        File(dir, "hang-20261124-120000.txt").writeText("from 4.0.7")
        prefs.edit().putBoolean("bad_exit", true).apply()
        assertEquals("from 4.0.7", log().startRun().report!!.readText())
    }

    @Test
    fun onlyTheNewestReportsAreKept() {
        val log = log()
        for (i in 1..8) log.write("crash-$i.txt", "$i")!!.setLastModified(i * 10_000L)
        log.write("crash-9.txt", "9")
        assertEquals(5, dir.listFiles()!!.size)
        assertFalse(File(dir, "crash-1.txt").exists())
        assertTrue(File(dir, "crash-9.txt").exists())
    }
}
