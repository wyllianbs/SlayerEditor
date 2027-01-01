package com.slayereditor.app.security

import com.slayereditor.app.testing.Privates
import com.slayereditor.app.testing.Shell
import com.slayereditor.app.ui.EditorViewModel
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Run builds shell command lines from file and folder names, and the package picker
 * passes hand-typed package names to apt. Both must reach the shell as data only.
 */
class ShellQuotingTest {
    // The helpers are pure; no view model needs to be started for them.
    private val vm = Privates.blank(EditorViewModel::class.java)

    private fun quote(s: String) = Privates.call(vm, "shellQuote", s) as String

    @Suppress("UNCHECKED_CAST")
    private fun sanitize(s: String) = Privates.call(vm, "sanitizeManual", s) as List<String>

    @Test
    fun hostileFileNamesReachTheShellUnchanged() {
        assumeTrue("needs bash", Shell.bash != null)
        val names = listOf(
            "main.c", "my file.c", "it's.c", "\"q\".c", "\$(touch pwned).c", "`id`.c", "a;b&&c|d.c",
            "*.c", "-rf", "~/x.c", "tab\tname.c", "new\nline.c", "ação 日本.c", "back\\slash.c", "!history.c",
        )
        for (name in names) {
            val r = Shell.bash("printf '%s' ${quote(name)}")
            assertEquals("quoting of [$name]", name, r.out)
        }
    }

    @Test
    fun handTypedPackagesKeepOnlyPlainPackageNames() {
        assertEquals(
            listOf("htop", "libssl-dev", "g++", "python3.13", "libc6:arm64", "fonts-noto"),
            sanitize("  htop libssl-dev\tg++\npython3.13 libc6:arm64 fonts-noto "),
        )
        // Options, shell syntax and globs never reach apt.
        val rejected = listOf(
            "-o", "--allow-unauthenticated", "-y", "\$(id)", "`id`", "a;b", "a&&b", "a|b", "a>b", "*", "py?", "[ab]",
            "'quoted'", "\"q\"", "a/b", "../x", "pkg=1.0", "~user", "\\x",
        )
        for (token in rejected) assertEquals("[$token] must be dropped", emptyList<String>(), sanitize(token))
    }
}
