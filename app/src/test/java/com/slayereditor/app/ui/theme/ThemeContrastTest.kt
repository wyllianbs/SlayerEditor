package com.slayereditor.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

/** Every theme, dark and light, must keep code readable (WCAG contrast ratios). */
class ThemeContrastTest {

    private fun channel(c: Float) = if (c <= 0.03928f) c / 12.92f else ((c + 0.055f) / 1.055f).toDouble().pow(2.4).toFloat()
    private fun luminance(c: Color) = 0.2126f * channel(c.red) + 0.7152f * channel(c.green) + 0.0722f * channel(c.blue)
    private fun contrast(a: Color, b: Color): Float {
        val la = luminance(a); val lb = luminance(b)
        return (max(la, lb) + 0.05f) / (min(la, lb) + 0.05f)
    }

    private fun check(min: Float, pick: (SlayerColors) -> Pair<Color, Color>, what: String) {
        val problems = ThemePreset.entries.flatMap { preset ->
            listOf(true, false).mapNotNull { dark ->
                val (fg, bg) = pick(getColors(preset, dark))
                val ratio = contrast(fg, bg)
                if (ratio < min) "$preset ${if (dark) "dark" else "light"} $what: %.2f < $min".format(ratio) else null
            }
        }
        assertTrue(problems.joinToString("\n"), problems.isEmpty())
    }

    @Test fun codeTextIsReadable() = check(4.5f, { it.text to it.editorBackground }, "text")

    @Test fun syntaxColorsAreVisible() {
        check(3f, { it.keyword to it.editorBackground }, "keyword")
        check(3f, { it.string to it.editorBackground }, "string")
        check(3f, { it.type to it.editorBackground }, "type")
    }

    // Plain terminal output is drawn in the theme's text color.
    @Test fun terminalTextIsReadable() = check(4.5f, { it.text to it.terminalBackground }, "terminal text")

    @Test fun highContrastIsReallyHigh() {
        listOf(true, false).forEach { dark ->
            val c = getColors(ThemePreset.HIGH_CONTRAST, dark)
            assertTrue(contrast(c.text, c.editorBackground) >= 15f)
        }
    }

    // Run, Stop and the keyboard lock: a colored icon on the faint chip every button has.
    @Test fun runAndStopStandOutAndAreGreenAndRedInEveryTheme() {
        for ((what, color) in listOf<Pair<String, (SlayerColors) -> Color>>("run" to { it.actionGreen() }, "stop" to { it.actionRed() })) {
            check(3f, { color(it) to it.primary.copy(alpha = 0.08f).compositeOver(it.surface) }, what)
        }
        ThemePreset.entries.forEach { preset -> listOf(true, false).forEach { dark ->
            val c = getColors(preset, dark)
            val (green, red) = hue(c.actionGreen()) to hue(c.actionRed())
            assertTrue("$preset $dark: run is not green ($green)", green in 60f..175f)
            assertTrue("$preset $dark: stop is not red ($red)", red >= 330f || red in 0f..20f)
        } }
    }
}
