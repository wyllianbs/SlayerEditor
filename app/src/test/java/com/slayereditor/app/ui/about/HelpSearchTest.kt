package com.slayereditor.app.ui.about

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HelpSearchTest {

    @Test fun accentsAndCaseAreIgnored() {
        assertEquals("configuracoes", fold("Configurações"))
        assertEquals("parametres", fold("Paramètres"))
        assertTrue(fold("Personalização de Linguagens").contains(fold("LINGUAGEM".dropLast(1))))
    }

    @Test fun nonLatinTextIsKept() {
        assertEquals("设置", fold("设置"))
        assertEquals("ターミナル", fold("ターミナル"))
    }

    @Test fun everySectionHasTopics() {
        assertTrue(helpSections.isNotEmpty())
        helpSections.forEach { assertTrue(it.items.isNotEmpty()) }
    }
}
