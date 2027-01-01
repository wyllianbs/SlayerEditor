package com.slayereditor.app.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

/** Above the 3:1 that WCAG asks of icons. */
private const val ACTION_MIN_CONTRAST = 3.5f

private val GREEN_HUES = 65f..170f
private val RED_HUES = 335f..375f

/** Run, and the on-screen keyboard when allowed: the theme's own green, readable on the bar. */
internal fun SlayerColors.actionGreen(): Color =
    // Gruvbox's green is closer to yellow, and its "cyan" is a green.
    pick(GREEN_HUES, listOf(ansiGreen, ansiBrightGreen, ansiCyan)) ?: readable(if (onDark()) Color(0xFFA6E3A1) else Color(0xFF40A02B))

/** Stop, and the on-screen keyboard when locked: the theme's own red, readable on the bar. */
internal fun SlayerColors.actionRed(): Color =
    pick(RED_HUES, listOf(ansiRed, ansiBrightRed)) ?: readable(if (onDark()) Color(0xFFF38BA8) else Color(0xFFD20F39))

private fun SlayerColors.onDark() = surface.luminance() < 0.18f

private fun SlayerColors.pick(hues: ClosedFloatingPointRange<Float>, candidates: List<Color>): Color? =
    candidates.firstOrNull { c -> hue(c).let { it in hues || it + 360f in hues } }?.let { readable(it) }

/** [color], moved toward white (dark bar) or black (light bar) only as far as it needs to stand out. */
private fun SlayerColors.readable(color: Color): Color {
    val end = if (onDark()) Color.White else Color.Black
    return (0..20).asSequence().map { lerp(color, end, it / 20f) }.first { actionContrast(it) >= ACTION_MIN_CONTRAST || it == end }
}

/** Contrast of [color] as an icon on the faint chip every button of the bars has. */
private fun SlayerColors.actionContrast(color: Color): Float = contrast(color, primary.copy(alpha = 0.08f).compositeOver(surface))

private fun contrast(a: Color, b: Color): Float {
    val la = a.luminance(); val lb = b.luminance()
    return (maxOf(la, lb) + 0.05f) / (minOf(la, lb) + 0.05f)
}

/** Hue in degrees, 0 to 360; -1 for a gray. */
internal fun hue(c: Color): Float {
    val max = maxOf(c.red, c.green, c.blue); val d = max - minOf(c.red, c.green, c.blue)
    if (d < 0.05f) return -1f
    val h = when (max) {
        c.red -> (c.green - c.blue) / d
        c.green -> (c.blue - c.red) / d + 2f
        else -> (c.red - c.green) / d + 4f
    }
    return (h * 60f + 360f) % 360f
}
