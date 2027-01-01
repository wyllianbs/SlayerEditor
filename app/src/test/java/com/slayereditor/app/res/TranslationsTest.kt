package com.slayereditor.app.res

import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

/** Every language must have every string, with the same format placeholders. */
class TranslationsTest {

    private val resDir = File("src/main/res")
    private val locales = listOf("values-pt-rBR", "values-es", "values-fr", "values-de", "values-zh-rCN", "values-ja")
    private val placeholder = Regex("%(\\d+\\$)?[sd]")

    private fun load(dir: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(resDir, "$dir/strings.xml"))
        val nodes = doc.getElementsByTagName("string")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .filter { it.getAttribute("translatable") != "false" }
            .associate { it.getAttribute("name") to it.textContent }
    }

    private val base = load("values")

    @Test fun noStringIsMissing() {
        val problems = locales.flatMap { loc ->
            val keys = load(loc).keys
            (base.keys - keys).map { "$loc is missing $it" }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun noStaleStrings() {
        val problems = locales.flatMap { loc -> (load(loc).keys - base.keys).map { "$loc has unused $it" } }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun placeholdersMatch() {
        val problems = locales.flatMap { loc ->
            load(loc).mapNotNull { (key, text) ->
                val want = placeholder.findAll(base[key] ?: return@mapNotNull null).map { it.value }.sorted().toList()
                val got = placeholder.findAll(text).map { it.value }.sorted().toList()
                if (want != got) "$loc/$key: expected $want, found $got" else null
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    private fun arrays(dir: String): Map<String, Int> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(resDir, "$dir/strings.xml"))
        val nodes = doc.getElementsByTagName("string-array")
        return (0 until nodes.length).map { nodes.item(it) as Element }
            .associate { it.getAttribute("name") to it.getElementsByTagName("item").length }
    }

    @Test fun arraysHaveTheSameItemsEverywhere() {
        val want = arrays("values")
        val problems = locales.flatMap { loc ->
            val got = arrays(loc)
            want.mapNotNull { (name, n) -> if (got[name] != n) "$loc/$name: expected $n items, found ${got[name]}" else null }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    /** The items of the arrays (the tips that go by in the terminal's ticker). */
    private fun tips(dir: String): Map<String, String> {
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(File(resDir, "$dir/strings.xml"))
        val nodes = doc.getElementsByTagName("string-array")
        return (0 until nodes.length).map { nodes.item(it) as Element }.flatMap { array ->
            val items = array.getElementsByTagName("item")
            (0 until items.length).map { "${array.getAttribute("name")}[$it]" to items.item(it).textContent }
        }.toMap()
    }

    /** "Settings › Languages & packages" must name the button, menu or section as the screen does. */
    @Test fun menuPathsUseTheNamesOnTheScreen() {
        // A name inside a longer word is not that name. Japanese and Chinese have no spaces or case.
        fun Char?.inWord() = this != null && (isUpperCase() || isLowerCase())
        val problems = (locales + "values").flatMap { loc ->
            val texts = load(loc)
            // Help's own titles are not on the screen it describes.
            val names = texts.filterKeys { !it.startsWith("help_") }.values.map { it.trim().lowercase() }.filter { it.isNotEmpty() }
            (texts + tips(loc)).flatMap { (key, text) ->
                val steps = text.split("›").map { it.trim() }
                steps.mapIndexedNotNull { i, step ->
                    val low = step.lowercase()
                    val starts = i == 0 || names.any { low.startsWith(it) && !step.getOrNull(it.length).inWord() }
                    // Safe start is in the menu of the app's icon, which has no name.
                    val ends = i == steps.lastIndex || key == "help_tip_safe_body" ||
                        names.any { low.endsWith(it) && !step.getOrNull(step.length - it.length - 1).inWord() }
                    if (starts && ends) null else "$loc/$key: nothing on the screen is called \"$step\""
                }
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun noEmptyTranslation() {
        val problems = locales.flatMap { loc ->
            load(loc).filter { (k, v) -> v.isBlank() && base[k]?.isNotBlank() == true }.keys.map { "$loc/$it is empty" }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }
}
