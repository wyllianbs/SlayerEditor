package com.slayereditor.app.ui.about

import com.slayereditor.app.testing.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Everything the app ships from others is on the licenses screen, with its license text. */
class LicensesTest {
    private val folder = File(Sources.assets, "licenses")
    private val covered = licensedComponents.flatMap { it.covers }

    private fun isCovered(group: String) = covered.any { if (it.endsWith(".")) group.startsWith(it) else group == it }

    @Test
    fun everyNativeLibraryIsListed() {
        val shipped = File(Sources.main, "jniLibs").walkTopDown().filter { it.isFile }.map { it.name }.toSet()
        assertTrue(shipped.isNotEmpty())
        assertEquals(emptySet<String>(), shipped - covered.toSet())
    }

    @Test
    fun everyBundledScriptIsListed() {
        val shipped = Sources.assets.listFiles().orEmpty().filter { ".min." in it.name }.map { it.name.substringBefore('.') }.toSet()
        assertTrue(shipped.isNotEmpty())
        assertEquals(emptySet<String>(), shipped - covered.toSet())
    }

    @Test
    fun everyDependencyIsListed() {
        val groups = Regex("""^\s*implementation (?:platform\()?'([^:']+):""", RegexOption.MULTILINE)
            .findAll(Sources.text("build.gradle")).map { it.groupValues[1] }.toSet()
        assertTrue(groups.size >= 5)
        assertEquals(emptyList<String>(), groups.filterNot(::isCovered))
    }

    @Test
    fun everyLicenseTextIsBundledAndUsed() {
        val used = licensedComponents.flatMap { it.texts }.toSet()
        assertEquals(folder.list().orEmpty().toSet(), used)
        assertTrue(licensedComponents.all { it.texts.isNotEmpty() && it.url.startsWith("https://") })
        fun text(name: String) = File(folder, name).readText()
        assertTrue("GNU GENERAL PUBLIC LICENSE" in text("GPL-2.0-proot.txt") && "Version 2, June 1991" in text("GPL-2.0-proot.txt"))
        // The LGPL 3 is a set of permissions on top of the GPL 3: both have to be there.
        assertEquals(listOf("LGPL-3.0.txt", "GPL-3.0.txt"), licensedComponents.single { it.name.startsWith("talloc") }.texts)
        assertTrue("NOTICE-apache-commons.txt" in licensedComponents.single { "org.apache.commons" in it.covers }.texts)
    }

    @Test
    fun theGplComponentsOfferTheirSource() {
        val native = licensedComponents.filter { c -> c.covers.any { it.endsWith(".so") } }
        assertEquals(3, native.size)
        assertTrue(native.all { it.url == PROOT_SOURCE_URL && it.note != null })
    }

    @Test
    fun paragraphsKeepEveryWordAndDropOnlyTheWrapping() {
        folder.listFiles().orEmpty().forEach { f ->
            val text = f.readText()
            val words = Regex("""\S+""")
            assertEquals(f.name, words.findAll(text).map { it.value }.toList(), licenseParagraphs(text).flatMap { p -> words.findAll(p).map { it.value } })
        }
        assertEquals(
            listOf("Title\nCopyright A", "A line that is long enough to have been wrapped by its author goes on."),
            licenseParagraphs("Title\nCopyright A\n\n  A line that is long enough to have been wrapped by its\n  author goes on.\n"),
        )
    }

    @Test
    fun aboutLeadsToTheLicenses() {
        val about = Sources.stripComments(Sources.kt("ui/about/AboutSheet.kt"))
        assertTrue("R.string.licenses_title" in about && "LicensesSheet(" in about)
    }
}
