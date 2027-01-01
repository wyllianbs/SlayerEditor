package com.slayereditor.app.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.slayereditor.app.ui.theme.SlayerTheme

/**
 * The gutter: line numbers and fold markers, drawn on one canvas next to the text.
 *
 * Each number sits on the row where its line starts in [layout] (the text field's own
 * layout), so it follows wrapped lines (a long line takes several rows, its number one)
 * and folded blocks. Only the rows on screen are drawn: [scroll] and [viewport] give the
 * visible part of the scrolled content, read while drawing, so scrolling only redraws
 * and typing does not rebuild one composable per line of the file.
 */
@Composable
fun LineNumbers(
    text: String,
    fontSize: Float,
    fontFamily: FontFamily,
    /** The text field's layout (of the shown, possibly folded, text); null before the first one. */
    layout: TextLayoutResult?,
    /** Position in the shown (folded) text -> real text position. */
    original: (Int) -> Int,
    /** Space above the text in the field (its vertical padding). */
    topPadding: Dp,
    scroll: () -> Int,
    viewport: () -> Int,
    modifier: Modifier = Modifier,
    /** 0-based line -> most severe LSP diagnostic on it (1 error, 2 warning, ...). */
    lineSeverity: Map<Int, Int> = emptyMap(),
    /** False when line numbers are off in Settings: only the fold column is drawn. */
    showNumbers: Boolean = true,
    /** Header line of each foldable block -> whether it is folded; null = no fold column. */
    foldMarkers: Map<Int, Boolean>? = null,
) {
    val colors = SlayerTheme.colors
    val density = LocalDensity.current
    // Every number on screen is measured on each frame of a scroll: the cache must hold them
    // all (the default keeps 8, so a screenful was measured again and again).
    val measurer = rememberTextMeasurer(cacheSize = GUTTER_MEASURE_CACHE)
    val lineStarts = remember(text) { CodeFolding.lineStarts(text) }
    val digits = lineStarts.size.toString().length
    val numberStyle = TextStyle(fontSize = fontSize.sp, fontFamily = fontFamily, lineHeight = (fontSize * 1.5f).sp)
    val markerStyle = TextStyle(fontSize = fontSize.sp, lineHeight = (fontSize * 1.5f).sp)
    val numberWidth = remember(digits, fontSize, fontFamily) {
        if (showNumbers) measurer.measure("8".repeat(digits), numberStyle).size.width else 0
    }
    val markerWidth = with(density) { if (foldMarkers != null) (fontSize * 1.4f).dp.roundToPx() else 0 }
    val top = with(density) { topPadding.toPx() }
    val width = with(density) { (numberWidth + markerWidth).toDp() }

    /** The real line that starts at layout row [row], or -1 (a wrapped continuation row). */
    fun lineOfRow(l: TextLayoutResult, row: Int): Int {
        // A row starts a line when its first character is the first of a real line; a
        // fold placeholder never starts a row, so the mapping is exact there.
        val idx = lineStarts.binarySearch(original(l.getLineStart(row)))
        return if (idx >= 0) idx else -1
    }

    Canvas(
        modifier = modifier
            .width(width),
            // No pointer input here: in the editor's vertical scroll this canvas has no
            // height of its own (it draws over the text's rows). The editor's row, as tall
            // as the text, takes the taps in the gutter column (see gutterLineAt).
    ) {
        val l = layout ?: return@Canvas
        if (l.lineCount == 0) return@Canvas
        val from = l.getLineForVerticalPosition((scroll() - top).coerceAtLeast(0f))
        val to = l.getLineForVerticalPosition(scroll() + viewport() - top)
        for (row in from..to) {
            val line = lineOfRow(l, row)
            if (line < 0) continue
            // By the baseline, not the top of the row: the text's first row and a label measured
            // on its own have no space above, the other rows do (they came out ~4 dp too high).
            val baseline = top + l.getLineBaseline(row)
            if (showNumbers) {
                val color = when (lineSeverity[line]) {
                    1 -> DiagnosticColors.ERROR
                    2 -> DiagnosticColors.WARNING
                    else -> colors.textSecondary.copy(alpha = 0.5f)
                }
                val label = measurer.measure((line + 1).toString(), numberStyle.copy(color = color))
                drawText(label, topLeft = Offset((numberWidth - label.size.width).toFloat(), baseline - label.firstBaseline))
            }
            val folded = foldMarkers?.get(line) ?: continue
            val marker = measurer.measure(
                if (folded) "▸" else "▾",
                markerStyle.copy(color = if (folded) colors.primary else colors.textSecondary.copy(alpha = 0.6f)),
            )
            drawText(marker, topLeft = Offset(numberWidth + (markerWidth - marker.size.width) / 2f, baseline - marker.firstBaseline))
        }
    }
}

/** Measured labels kept by the gutter: a tall screen's numbers (in each diagnostic color) and the fold markers. */
internal const val GUTTER_MEASURE_CACHE = 512

/**
 * The real line (0-based) whose row is at [y] (px below the top of the text, padding
 * removed) in [layout], or -1 for a wrapped continuation row. [lineStarts] are the real
 * text's line starts and [original] maps a shown (possibly folded) position to the real one.
 */
internal fun gutterLineAt(layout: TextLayoutResult, lineStarts: IntArray, original: (Int) -> Int, y: Float): Int {
    if (layout.lineCount == 0) return -1
    val row = layout.getLineForVerticalPosition(y.coerceAtLeast(0f))
    val idx = lineStarts.binarySearch(original(layout.getLineStart(row)))
    return if (idx >= 0) idx else -1
}
