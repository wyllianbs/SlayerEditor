package com.slayereditor.app.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LanguageCatalogTest {

    private val builtInExts = setOf("c", "cpp", "js", "py")

    @Test fun detectsInstalledLanguages() {
        val installed = setOf("rustc", "go", "ruby")
        val got = LanguageCatalog.detect({ it in installed }, emptySet(), emptySet(), builtInExts)
        assertEquals(setOf("Rust", "Go", "Ruby"), got.map { it.name }.toSet())
    }

    @Test fun rustIsCompiledWithTheRightTool() {
        val rust = LanguageCatalog.detect({ it == "rustc" }, emptySet(), emptySet(), builtInExts).single()
        assertEquals("rustc", rust.tool)
        assertEquals("rs", rust.extension)
        assertTrue(rust.compiled)
    }

    // Compiled with `go build`, so "Execute after build" applies and is on by default.
    @Test fun goIsBuiltAndCompiled() {
        val go = LanguageCatalog.detect({ it == "go" }, emptySet(), emptySet(), builtInExts).single()
        assertEquals("go build", go.tool)
        assertTrue(go.compiled)
    }

    @Test fun nothingInstalledAddsNothing() {
        assertTrue(LanguageCatalog.detect({ false }, emptySet(), emptySet(), builtInExts).isEmpty())
    }

    @Test fun skipsLanguagesAlreadyAddedByName() {
        val got = LanguageCatalog.detect({ true }, setOf("Rust"), emptySet(), builtInExts)
        assertTrue(got.none { it.name == "Rust" })
    }

    @Test fun skipsExtensionsAlreadyTaken() {
        // A user custom language already using ".rb" blocks Ruby.
        val got = LanguageCatalog.detect({ true }, emptySet(), setOf("rb"), builtInExts)
        assertTrue(got.none { it.extension == "rb" })
    }

    @Test fun neverReAddsTheBuiltInLanguages() {
        // Even if some tool named like a built-in were installed, built-in extensions are reserved.
        val got = LanguageCatalog.detect({ true }, emptySet(), emptySet(), builtInExts)
        assertTrue(got.none { it.extension in builtInExts })
    }

    @Test fun catalogHasNoDuplicateNamesOrExtensions() {
        assertEquals(LanguageCatalog.all.size, LanguageCatalog.all.map { it.name.lowercase() }.toSet().size)
        assertEquals(LanguageCatalog.all.size, LanguageCatalog.all.map { it.extension.lowercase() }.toSet().size)
    }

    @Test fun everyCatalogEntryHasATemplate() {
        // Detection only makes sense if the new file gets a real template, not a bash echo.
        for (k in LanguageCatalog.all) {
            val tpl = CodeTemplates.templateFor(k.name, k.tool, k.extension)
            assertTrue("${k.name} fell back to echo", !tpl.contains("echo \"Hello, World!\""))
        }
    }
}
