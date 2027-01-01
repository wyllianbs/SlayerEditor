package com.slayereditor.app.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ProcScanTest {
    @get:Rule val tmp = TemporaryFolder()

    @Test fun parsesStatEvenWithOddNames() {
        assertEquals(812, ProcScan.statGroup("4321 (libproot_loade) S 812 812 812 34816 812 0"))
        assertEquals(77, ProcScan.statGroup("99 (a) b) c) R 5 77 5 0"))
    }

    @Test fun findsTheToolFromArgv() {
        assertEquals("apt", ProcScan.programName("/usr/bin/apt\u0000upgrade\u0000-y\u0000".toByteArray()))
        assertEquals("pip", ProcScan.programName("python3\u0000-m\u0000pip\u0000install\u0000".toByteArray()))
        assertEquals("npm", ProcScan.programName("node\u0000/usr/bin/npm\u0000i\u0000".toByteArray()))
    }

    @Test fun matchesOnlyTheGivenGroups() {
        val proc = tmp.newFolder("proc")
        fun p(pid: Int, pgrp: Int, cmd: String) = File(proc, "$pid").apply {
            mkdirs()
            File(this, "stat").writeText("$pid (libproot_loade) S 1 $pgrp $pgrp 0")
            File(this, "cmdline").writeText(cmd.replace(' ', '\u0000'))
        }
        p(10, 10, "bash --login")
        p(20, 20, "apt-get install -y gcc")
        assertTrue(ProcScan.groupsRun(setOf(20), proc = proc))
        assertFalse(ProcScan.groupsRun(setOf(10), proc = proc))
        assertFalse(ProcScan.groupsRun(emptySet(), proc = proc))
    }
}
