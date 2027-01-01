package com.slayereditor.app.ui.editor

import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureResult
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize

/**
 * Makes an empty layer as large as the text field ([size], read while measuring), to take
 * the gestures over it.
 *
 * Not `matchParentSize()` (nor any fixed size): those hand the size down as [Constraints],
 * which pack width and height into 31 bits. A field wider than 8190 px (lines do not wrap)
 * may then be at most 65534 px tall, about 1200 lines on a phone, and one line of 262143 px
 * does not fit at all: the app crashed with "Can't represent a width of ... and height of
 * ... in Constraints". What a layout reports has no such limit.
 */
internal fun Modifier.coverText(size: () -> IntSize): Modifier =
    layout { measurable, _ -> measureCover(measurable, size()) }

internal fun MeasureScope.measureCover(measurable: Measurable, size: IntSize): MeasureResult {
    val content = measurable.measure(Constraints())
    return layout(size.width, size.height) { content.place(0, 0) }
}
