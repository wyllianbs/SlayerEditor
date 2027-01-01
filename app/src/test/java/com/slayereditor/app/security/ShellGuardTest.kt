package com.slayereditor.app.security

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
 * The destructive-command guard (assets/slayer_guard.sh). The lists are checked by
 * matching the guard's own regular expressions against command lines; dangerous
 * commands are NEVER executed. The end-to-end checks only run commands that are
 * harmless even if the guard failed (they target a throwaway folder).
 */
class ShellGuardTest {
    // A hung tool or pipe fails the test instead of blocking the build.
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    @get:Rule val tmp = TemporaryFolder()

    private lateinit var dir: File
    private lateinit var guard: File

    @Before
    fun setUp() {
        assumeTrue("needs bash", Shell.bash != null)
        dir = tmp.newFolder("slayer")
        guard = File(dir, "guard.sh")
        guard.writeText(File(Sources.assets, "slayer_guard.sh").readText().replace("/etc/slayer", dir.path))
        File(dir, "guard_enabled").createNewFile()
        File(dir, "blocked_message").writeText("BLOCKED-BY-GUARD")
    }

    /** Which of [commands] the guard's [mode] regex blocks (true) — matched, never run. */
    private fun blocked(mode: String, commands: List<String>): Map<String, Boolean> {
        val list = File(dir, "commands.txt").apply { writeText(commands.joinToString("\n", postfix = "\n")) }
        val re = "__slayer_guard_re_$mode"
        val r = Shell.bash(
            ". '${guard.path}'; trap - DEBUG; " +
                "while IFS= read -r c; do if [[ \$c =~ \$$re ]]; then echo B; else echo A; fi; done < '${list.path}'",
        )
        val verdicts = r.out.lines().filter { it == "A" || it == "B" }
        assertEquals(r.out, commands.size, verdicts.size)
        return commands.zip(verdicts.map { it == "B" }).toMap()
    }

    private fun assertBlocked(mode: String, commands: List<String>) {
        val missed = blocked(mode, commands).filterValues { !it }.keys
        assertTrue("not blocked ($mode): $missed", missed.isEmpty())
    }

    private fun assertAllowed(mode: String, commands: List<String>) {
        val wrong = blocked(mode, commands).filterValues { it }.keys
        assertTrue("blocked by mistake ($mode): $wrong", wrong.isEmpty())
    }

    @Test
    fun thePromptBlocksTheClassicDisasters() = assertBlocked(
        "interactive",
        listOf(
            "rm -rf /", "rm -rf ~", "rm -rf *", "rm -fr .", "sudo rm -rf /", "\\rm -rf /", "command rm -rf /",
            "rm -r /usr", "rm -rf ../..", "mkfs.ext4 /dev/sda1", "dd if=/dev/zero of=/dev/sda", "chmod -R 777 /",
            "chown -R nobody /", "find / -name x -delete", "find / -type f | xargs rm", "mv / /tmp/x",
            "echo x > /etc/passwd", ":> /etc/hosts", "wipefs -a /dev/sda", "cat x > /dev/sda",
        ),
    )

    @Test
    fun thePromptLetsEverydayCommandsThrough() = assertAllowed(
        "interactive",
        listOf(
            "ls -la /", "rm notes.txt", "rm -i notes.txt", "git rm --cached x.c", "grep -rf patterns.txt src",
            "make clean", "mkdir -p build", "cat /etc/hostname", "find . -name '*.o'", "dd if=a.img of=b.img",
            "chmod 644 main.c", "mv a.c b.c", "python3 rmtree.py", "npm run format", "echo hi > /dev/null",
        ),
    )

    @Test
    fun scriptsAreOnlyStoppedForCatastrophes() {
        assertBlocked("script", listOf("rm -rf /", "rm -rf ~", "rm -rf \$HOME", "rm -rf *", "rm -rf /*", "mkfs.ext4 /dev/sdb"))
        assertAllowed("script", listOf("rm -rf /tmp/build", "rm -rf build", "rm -f *.o", "rm -rf ./dist", "rm -rf node_modules"))
    }

    private fun victim(name: String) = tmp.newFolder(name).also { File(it, "keep.txt").writeText("keep") }

    /**
     * An interactive shell like the app's terminal: the guard comes from the startup file
     * and the commands are typed (read from stdin). Not `bash -i -c`: there bash treats
     * the startup file's extdebug as a request for its debugger and switches it off.
     */
    private fun typeAtThePrompt(vararg commands: String): Shell.Result {
        val rc = File(dir, "rc").apply { writeText(". '${guard.path}'\n") }
        return Shell.run(listOf(Shell.bash!!, "--rcfile", rc.path, "-i"), stdin = commands.joinToString("\n", postfix = "\nexit\n"))
    }

    @Test
    fun atThePromptABlockedCommandIsSkippedAndTheNextOneRuns() {
        val victim = victim("victim")
        val made = File(dir, "made")
        val r = typeAtThePrompt("rm -rf '${victim.path}'", "touch '${made.path}'")
        assertTrue("the guarded command ran: ${r.out}", File(victim, "keep.txt").exists())
        assertTrue(r.out, r.out.contains("BLOCKED-BY-GUARD"))
        assertTrue("the command after it still runs", made.exists())
    }

    @Test
    fun turnedOffInSettingsTheGuardStepsAside() {
        File(dir, "guard_enabled").delete()
        val victim = victim("victim-off")
        typeAtThePrompt("rm -rf '${victim.path}'")
        assertFalse(victim.exists())
    }

    @Test
    fun aScriptIsAbortedOnACatastrophicCommand() {
        val victim = victim("victim-script")
        val script = File(dir, "clean.sh").apply { writeText("rm -rf *\necho survived\n") }
        assertTrue(victim.canonicalPath.startsWith(tmp.root.canonicalPath)) // never run elsewhere
        val r = Shell.run(listOf(Shell.bash!!, script.path), env = mapOf("BASH_ENV" to guard.path), dir = victim)
        assertEquals(r.out, 126, r.exit)
        assertTrue(File(victim, "keep.txt").exists())
        assertFalse(r.out.contains("survived"))
    }

    @Test
    fun theGuardScriptIsValidBash() {
        assertEquals(0, Shell.run(listOf(Shell.bash!!, "-n", guard.path)).exit)
    }
}
