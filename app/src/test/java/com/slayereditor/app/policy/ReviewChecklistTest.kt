package com.slayereditor.app.policy

import com.slayereditor.app.testing.Sources
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * docs/review-checklist.md stays true to the tests: every test it names exists, and every
 * test class is named in it (a new suite must be placed in the checklist). The file is kept
 * out of the repository: only the release machine has it.
 */
class ReviewChecklistTest {
    private val file = File(Sources.project, "docs/review-checklist.md")
    private val checklist by lazy { file.readText() }
    private val tests = File(Sources.module, "src/test/java").walkTopDown().filter { it.isFile && it.name.endsWith("Test.kt") }.toList()

    @Before
    fun needsTheChecklist() = assumeTrue("no docs/ here (it is not in git)", file.isFile)

    @Test
    fun everyTestTheChecklistNamesExists() {
        val missing = Regex("""`([A-Z]\w*Test)(?:\.(\w+))?`""").findAll(checklist).mapNotNull { m ->
            val (cls, method) = m.destructured
            val file = tests.firstOrNull { it.name == "$cls.kt" } ?: return@mapNotNull "class $cls"
            if (method.isNotEmpty() && !Regex("""fun `?$method`?\(""").containsMatchIn(file.readText())) "$cls.$method" else null
        }.toList()
        assertTrue("docs/review-checklist.md names tests that do not exist:\n${missing.joinToString("\n")}", missing.isEmpty())
    }

    @Test
    fun everyTestClassIsInTheChecklist() {
        val absent = tests.map { it.name.removeSuffix(".kt") }.filter { "`$it`" !in checklist && "`$it." !in checklist }
        assertTrue("add these to docs/review-checklist.md:\n${absent.joinToString("\n")}", absent.isEmpty())
    }

    @Test
    fun theSmokeChecksTheChecklistNamesAreRun() {
        assumeTrue("no tools/ here (it is not in git)", Sources.tools.isDirectory)
        val script = File(Sources.tools, "smoke/run-matrix.sh").readText()
        val named = Regex("""(?<![A-Z-])(S-[A-Z]+(?:-[A-Z]+)?)\b""").findAll(checklist).map { it.groupValues[1] }.toSet()
        val unknown = named.filter { it !in script }
        assertTrue("smoke checks named in the checklist but not run by the script: $unknown", unknown.isEmpty())
    }
}
