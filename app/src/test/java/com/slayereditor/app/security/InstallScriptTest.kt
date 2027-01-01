package com.slayereditor.app.security

import com.slayereditor.app.engine.AppStrings
import com.slayereditor.app.engine.LinuxEnvironmentManager
import com.slayereditor.app.testing.Fakes
import com.slayereditor.app.testing.Shell
import com.slayereditor.app.testing.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The first-run install script (assets/install_compilers.sh) with the files the app
 * writes for it, run by the real bash of the build machine against a fake apt/dpkg.
 * Nothing touches the machine's packages: every system tool the script calls is a
 * logging stub, and its absolute paths are pointed into a temporary folder.
 */
class InstallScriptTest {
    // A hung tool or pipe fails the test instead of blocking the build.
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var env: Fakes.Env
    private lateinit var linux: LinuxEnvironmentManager
    private lateinit var canary: File

    @Before
    fun setUp() {
        assumeTrue("needs bash", Shell.bash != null)
        env = Fakes.Env(tmp.newFolder())
        env.rootfs.mkdirs()
        linux = LinuxEnvironmentManager(env.app, AppStrings(env.app) { "system" })
        canary = File(env.base, "CANARY")
    }

    /** Translations are untrusted text for the shell: quotes, $(...), backticks, newlines. */
    private fun hostileMessages() = mapOf(
        "MSG_WAIT" to "Espere... it's \"quoted\" and 'single'",
        "MSG_UPDATE" to "\$(touch ${canary.path}) `touch ${canary.path}` \${HOME}",
        "MSG_WELCOME" to "line1\nline2 ; touch ${canary.path} ; echo",
        "MSG_COMPILERS" to "'; touch ${canary.path}; '",
        "MSG_DONE" to "back\\slash \\' end",
        "MSG_FAILED" to "日本語 ãéç 🎉 %s %d",
    )

    private val slayerDir get() = File(env.rootfs, "etc/slayer")

    @Test
    fun translatedMessagesAreReadLiterallyNeverRun() {
        val messages = hostileMessages()
        assertEquals("bash /etc/slayer/install_compilers.sh", linux.getInstallPackagesCommand(messages, listOf("gcc")))
        val keys = messages.keys.toList()
        val r = Shell.bash(". '${File(slayerDir, "install_messages").path}'; printf '%s\\0' ${keys.joinToString(" ") { "\"\$$it\"" }}")
        assertEquals(0, r.exit)
        assertEquals(keys.map { messages.getValue(it) }, r.out.split('\u0000').dropLast(1))
        assertFalse("a message ran a command", canary.exists())
    }

    @Test
    fun theTypedCommandNeverContainsTheMarkers() {
        val command = linux.getInstallPackagesCommand(hostileMessages(), listOf("gcc"), listOf("htop"))
        val script = File(Sources.assets, "install_compilers.sh").readText()
        for (marker in listOf(LinuxEnvironmentManager.PACKAGES_MARKER, LinuxEnvironmentManager.PACKAGES_DONE_MARKER)) {
            assertFalse(command.contains(marker))
            // `cat`-ing the script in a terminal must not look like a finished install either.
            assertFalse(script.contains(marker))
        }
    }

    private class Run(val out: String, val calls: List<String>)

    /** Runs the script as the app does, with apt, dpkg & co. replaced by logging stubs. */
    private fun runInstall(packages: List<String>, manual: List<String> = emptyList(), stubEnv: Map<String, String> = emptyMap()): Run {
        linux.getInstallPackagesCommand(hostileMessages(), packages, manual)
        val bin = tmp.newFolder("bin")
        val calls = File(env.base, "calls.log")
        val stub = """
            #!/bin/bash
            echo "${'$'}(basename "${'$'}0") ${'$'}*" >> "${'$'}CALLS"
            case "${'$'}(basename "${'$'}0") ${'$'}*" in
              *"install -y --no-install-recommends"*) [ -n "${'$'}FAIL_ALL" ] && exit 100
                 case "${'$'}*" in *htop*) [ -n "${'$'}FAIL_MANUAL" ] && exit 100;; esac;;
            esac
            exit 0
        """.trimIndent() + "\n"
        // cowsay/figlet are left out: without them the script prints its messages as plain text.
        for (tool in listOf("apt", "apt-get", "dpkg", "find", "tput")) {
            File(bin, tool).apply { writeText(stub); setExecutable(true) }
        }
        val lists = File(env.base, "lists").apply { mkdirs() }
        // The script's absolute paths, pointed into the test folder. busy() looks for apt
        // in /proc, which under proot sees only the loader (and here, the build machine).
        val script = File(slayerDir, "install_compilers.sh").readText()
            .replace("/etc/slayer", slayerDir.path)
            .replace("/var/lib/apt/lists", lists.path)
            .replace("if busy; then", "if false; then")
        val runFile = File(env.base, "run.sh").apply { writeText(script) }
        val r = Shell.run(
            listOf(Shell.bash!!, runFile.path),
            env = mapOf("PATH" to "${bin.path}:/usr/bin:/bin", "CALLS" to calls.path, "TERM" to "dumb") + stubEnv,
            dir = env.base,
        )
        return Run(r.out, if (calls.exists()) calls.readLines() else emptyList())
    }

    private fun Run.indexOf(prefix: String) = calls.indexOfFirst { it.startsWith(prefix) }

    @Test
    fun aSuccessfulInstallUpgradesDebianFirstAndReportsBothMarkers() {
        val run = runInstall(listOf("gcc", "libc6-dev"), manual = listOf("htop"))
        val configure = run.indexOf("dpkg --configure -a")
        val update = run.indexOf("apt -o DPkg::Lock::Timeout=600 update")
        val upgrade = run.calls.indexOfFirst { it.startsWith("apt ") && "full-upgrade -y" in it }
        val install = run.calls.indexOfFirst { it.endsWith("--no-install-recommends gcc libc6-dev") }
        val manual = run.calls.indexOfFirst { it.endsWith("--no-install-recommends htop") }
        assertTrue(run.calls.toString(), configure in 0 until update)
        assertTrue("apt full-upgrade must run before the packages are installed: ${run.calls}", update < upgrade && upgrade < install)
        assertTrue(run.calls.toString(), install < manual)
        val clean = run.indexOf("apt -o DPkg::Lock::Timeout=600 clean")
        assertTrue("the downloaded packages are deleted after the last install: ${run.calls}", manual < clean)
        val installed = run.out.indexOf(LinuxEnvironmentManager.PACKAGES_MARKER)
        val done = run.out.indexOf(LinuxEnvironmentManager.PACKAGES_DONE_MARKER)
        assertTrue(run.out, installed in 0 until done)
        assertFalse(canary.exists())
    }

    @Test
    fun aFailedInstallRetriesWithFreshListsAndOnlyReportsDone() {
        val run = runInstall(listOf("gcc"), stubEnv = mapOf("FAIL_ALL" to "1"))
        assertEquals(run.calls.toString(), 2, run.calls.count { it == "apt -o DPkg::Lock::Timeout=600 update" })
        assertFalse(run.out, run.out.contains(LinuxEnvironmentManager.PACKAGES_MARKER))
        assertTrue(run.out, run.out.contains(LinuxEnvironmentManager.PACKAGES_DONE_MARKER))
        assertTrue("the failure message is shown", run.out.contains("日本語 ãéç 🎉 %s %d"))
        assertTrue("a retry reuses the downloaded packages: ${run.calls}", run.calls.none { it.endsWith(" clean") })
    }

    @Test
    fun aMistypedExtraPackageDoesNotFailTheInstall() {
        val run = runInstall(listOf("gcc"), manual = listOf("htop"), stubEnv = mapOf("FAIL_MANUAL" to "1"))
        assertTrue(run.calls.toString(), run.calls.any { it.endsWith(" clean") })
        assertTrue(run.out, run.out.contains(LinuxEnvironmentManager.PACKAGES_MARKER))
        assertTrue(run.out, run.out.contains(LinuxEnvironmentManager.PACKAGES_DONE_MARKER))
    }

    @Test
    fun nothingSelectedStillTellsTheAppItFinished() {
        val run = runInstall(emptyList())
        assertTrue(run.out, run.out.contains(LinuxEnvironmentManager.PACKAGES_DONE_MARKER))
        assertTrue(run.calls.none { it.endsWith("--no-install-recommends") })
    }
}
