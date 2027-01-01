package com.slayereditor.app.policy

import com.slayereditor.app.engine.SessionStore
import com.slayereditor.app.engine.TextCodec
import com.slayereditor.app.testing.Shell
import com.slayereditor.app.testing.Sources
import com.slayereditor.app.ui.editor.Indentation
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeFalse
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** The user's files and tabs keep their bytes; texts, release notes and docs stay in step. */
class DataAndDocsTest {
    @get:Rule val tmp = TemporaryFolder()

    // ── File encodings and indentation ──

    @Test
    fun aByteOrderMarkSurvivesOpenAndSave() {
        val bytes = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte(), 'h'.code.toByte(), 'i'.code.toByte())
        val (text, charset) = TextCodec.decode(bytes)
        assertNull(charset)
        assertArrayEquals(bytes, TextCodec.encode(text, charset).first)
    }

    @Test
    fun windows1252FilesShowTheirQuotesAndDashes() {
        val bytes = byteArrayOf(0x93.toByte(), 'O'.code.toByte(), 'i'.code.toByte(), 0x94.toByte(), ' '.code.toByte(), 0x96.toByte(), ' '.code.toByte(), 0x80.toByte())
        val (text, charset) = TextCodec.decode(bytes)
        assertEquals("“Oi” – €", text)
        assertArrayEquals("saving writes the same bytes back", bytes, TextCodec.encode(text, charset).first)
    }

    @Test
    fun saveDoesNotRewriteSpaceIndentedLinesOfATabFile() {
        val onDisk = "\tint a;\n    int b; // indented with spaces\n  \tint c;\n"
        val shown = Indentation.expandLeadingTabs(onDisk, 4)
        assertEquals(onDisk, Indentation.retabLeading(shown, 4, original = onDisk))
        // An edited line gets the file's indentation style, the others stay as they were.
        val edited = shown.replace("int c;", "int c2;")
        assertEquals("\tint a;\n    int b; // indented with spaces\n\t  int c2;\n", Indentation.retabLeading(edited, 4, original = onDisk))
    }

    // ── Session store (the text of the open tabs) ──

    @Test
    fun aFailedSessionWriteKeepsThePreviousText() {
        assumeFalse("root ignores file permissions", Shell.isRoot)
        val dir = tmp.newFolder("session")
        SessionStore(dir).apply {
            save(mapOf("tab1" to "first"))
            dir.setWritable(false)
            try { save(mapOf("tab1" to "second")) } finally { dir.setWritable(true) }
        }
        assertEquals("first", SessionStore(dir).load("tab1"))
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".tmp") && it.length() > 0 && it.readText() == "second" })
    }

    @Test
    fun aTabWhoseWriteFailedIsWrittenOnTheNextSave() {
        val dir = tmp.newFolder("session2")
        val store = SessionStore(dir)
        val obstacle = File(dir, "tab1.txt").apply { mkdirs() }
        File(obstacle, "x").writeText("x") // a non-empty folder where the file should go: rename and delete fail
        store.save(mapOf("tab1" to "text"))
        obstacle.deleteRecursively()
        store.save(mapOf("tab1" to "text"))
        assertEquals("text", SessionStore(dir).load("tab1"))
    }

    // ── Translations ──

    private val locales = listOf("values-pt-rBR", "values-es", "values-fr", "values-de", "values-zh-rCN", "values-ja")
    private val placeholder = Regex("%(\\d+\\$)?[sd]")

    /** plural name -> quantity -> text */
    private fun plurals(dir: String): Map<String, Map<String, String>> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(Sources.main, "res/$dir/strings.xml"))
        val nodes = doc.getElementsByTagName("plurals")
        return (0 until nodes.length).map { nodes.item(it) as Element }.associate { p ->
            val items = p.getElementsByTagName("item")
            p.getAttribute("name") to (0 until items.length).map { items.item(it) as Element }.associate { it.getAttribute("quantity") to it.textContent }
        }
    }

    @Test
    fun pluralsExistInEveryLanguageWithTheSamePlaceholders() {
        val base = plurals("values")
        assertTrue(base.isNotEmpty())
        val problems = locales.flatMap { loc ->
            val got = plurals(loc)
            base.flatMap { (name, quantities) ->
                val want = placeholder.findAll(quantities.getValue("other")).map { it.value }.sorted().toList()
                val mine = got[name] ?: return@flatMap listOf("$loc is missing plurals $name")
                val other = mine["other"] ?: return@flatMap listOf("$loc/$name has no 'other'")
                val found = placeholder.findAll(other).map { it.value }.sorted().toList()
                if (found != want) listOf("$loc/$name: expected $want, found $found") else emptyList()
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    // ── Release notes, docs, repository ──

    private val versionName = Regex("""versionName\s*=\s*"([^"]+)"""").find(Sources.text("build.gradle"))!!.groupValues[1]
    private val versionCode = Regex("""versionCode\s*=\s*(\d+)""").find(Sources.text("build.gradle"))!!.groupValues[1]

    @Test
    fun theReleaseNotesOfThisVersionFitPlayInEveryLanguage() {
        // store-listing/ stays out of git: a fresh clone has none, the release machine has it.
        assumeTrue("no store-listing/ here (it is not in git)", File(Sources.project, "store-listing").isDirectory)
        val notes = File(Sources.project, "store-listing/release-notes-$versionName.txt")
        assertTrue("write $notes for the version being built", notes.isFile)
        val text = notes.readText()
        for (tag in listOf("en-IN", "pt-BR", "es-ES", "de-DE", "fr-FR", "ja-JP", "zh-CN")) {
            val body = Regex("<$tag>\\n?([\\s\\S]*?)</$tag>").find(text)?.groupValues?.get(1)?.trim()
            assertTrue("missing <$tag>", body != null)
            assertTrue("<$tag> has ${body!!.length} chars; Play allows 500", body.length <= 500)
            assertTrue("<$tag> does not name $versionName", versionName in body)
        }
    }

    @Test
    fun theHandoverNotesDescribeTheCurrentVersion() {
        // Development notes are kept out of the repository: only the release machine has them.
        val notes = File(Sources.project, "handover.md")
        assumeTrue("no handover.md here (it is not in git)", notes.isFile)
        val handover = notes.readText()
        assertTrue("handover.md lacks $versionName ($versionCode)", versionName in handover && versionCode in handover)
        for (topic in listOf("InstallService", "ProcScan", "LockableOutlinedTextField")) assertTrue("handover.md lacks $topic", topic in handover)
    }

    @Test
    fun theStoreListingStaysOutOfGit() {
        val git = Shell.which("git")
        assumeTrue("needs git", git != null)
        assumeTrue("no store-listing/ here (it is not in git)", File(Sources.project, "store-listing").isDirectory)
        for (path in listOf("store-listing/fgs-demo.mp4", "store-listing/thumb-1.png", "store-listing/en-US.txt", "store-listing/release-notes-$versionName.txt")) {
            val r = Shell.run(listOf(git!!, "-C", Sources.project.path, "check-ignore", "-q", path))
            assertEquals("$path is not ignored", 0, r.exit)
        }
    }
}
