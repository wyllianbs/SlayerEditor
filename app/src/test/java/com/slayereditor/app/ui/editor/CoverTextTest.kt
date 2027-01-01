package com.slayereditor.app.ui.editor

import androidx.compose.ui.layout.AlignmentLine
import androidx.compose.ui.layout.Measurable
import androidx.compose.ui.layout.MeasureScope
import androidx.compose.ui.layout.Placeable
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

/**
 * Play Console, 4.0.7: IllegalArgumentException in ConstraintsKt.throwInvalidConstraintException.
 * A layer over the editor's text took the text's size as constraints, which cannot hold a
 * long file (about 1200 lines on a phone) nor a very long line.
 */
class CoverTextTest {
    // 420 dpi, font 14: 4000 dp wide, 55 px a line. Seen in the emulator with 1300 lines and
    // with one line of 13000 characters.
    private val longFile = IntSize(10_500, 72_809)
    private val longLine = IntSize(262_184, 513)
    private val hugeFile = IntSize(400_000, 2_750_000) // 50 000 lines

    private val scope = object : MeasureScope {
        override val density = 1f
        override val fontScale = 1f
        override val layoutDirection = LayoutDirection.Ltr
    }

    private class Empty : Placeable() {
        override fun placeAt(position: IntOffset, zIndex: Float, layerBlock: (androidx.compose.ui.graphics.GraphicsLayerScope.() -> Unit)?) {}
        override fun get(alignmentLine: AlignmentLine) = AlignmentLine.Unspecified
    }

    private class Layer : Measurable {
        override val parentData: Any? = null
        override fun measure(constraints: Constraints): Placeable = Empty()
        override fun minIntrinsicWidth(height: Int) = 0
        override fun maxIntrinsicWidth(height: Int) = 0
        override fun minIntrinsicHeight(width: Int) = 0
        override fun maxIntrinsicHeight(width: Int) = 0
    }

    @Test
    fun theseSizesDoNotFitInConstraints() {
        // Why the size is never handed down: if this stops failing, Compose lifted the limit.
        for (size in listOf(longFile, longLine, hugeFile)) {
            assertThrows("$size", IllegalArgumentException::class.java) { Constraints.fixed(size.width, size.height) }
        }
    }

    @Test
    fun theLayerCoversTheWholeTextWhateverItsSize() {
        for (size in listOf(IntSize.Zero, IntSize(1080, 1920), longFile, longLine, hugeFile)) {
            val result = with(scope) { measureCover(Layer(), size) }
            assertEquals(size, IntSize(result.width, result.height))
        }
    }
}
