package com.slayereditor.app.ui.editor

/**
 * Undo/redo for one editor tab. A step is the whole text plus the caret/selection it
 * had, so undoing puts the caret back where the edit was (not at the end of the file).
 *
 * Typing is grouped like desktop editors do: letters typed in a row (pauses under
 * [groupMs]) are one step, and so are Backspaces in a row; a space, a new line, a paste
 * or a pause starts a new step. Older steps are dropped past [maxSteps] or once the
 * kept texts add up to more than [maxChars], so a big file cannot fill the memory.
 */
class UndoHistory(
    private val maxSteps: Int = 300,
    private val maxChars: Long = 16L * 1024 * 1024,
    private val groupMs: Long = 1_000,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    data class Entry(val text: String, val selStart: Int, val selEnd: Int)

    private enum class Kind { TYPE, DELETE, OTHER }

    private val undoStack = ArrayDeque<Entry>()
    private val redoStack = ArrayDeque<Entry>()
    private var lastKind: Kind? = null
    private var lastAt = 0L

    val canUndo: Boolean get() = undoStack.isNotEmpty()
    val canRedo: Boolean get() = redoStack.isNotEmpty()

    /** An edit changed the text from [before] (with its selection) to [after]. */
    fun record(before: Entry, after: String) {
        if (before.text == after) return
        val kind = kindOf(before.text, after)
        val now = clock()
        val grouped = kind != Kind.OTHER && kind == lastKind && now - lastAt < groupMs && undoStack.isNotEmpty()
        if (!grouped) {
            undoStack.addLast(before)
            trim()
        }
        lastKind = kind
        lastAt = now
        redoStack.clear()
    }

    /** The state to go back to (given the [current] one), or null when there is none. */
    fun undo(current: Entry): Entry? {
        val entry = undoStack.removeLastOrNull() ?: return null
        redoStack.addLast(current)
        lastKind = null
        return entry
    }

    fun redo(current: Entry): Entry? {
        val entry = redoStack.removeLastOrNull() ?: return null
        undoStack.addLast(current)
        lastKind = null
        return entry
    }

    private fun trim() {
        var total = undoStack.sumOf { it.text.length.toLong() }
        while (undoStack.size > 1 && (undoStack.size > maxSteps || total > maxChars)) {
            total -= undoStack.removeFirst().text.length
        }
    }

    private fun kindOf(before: String, after: String): Kind {
        val (start, end) = EditOps.insertedRange(before, after)
        return when {
            after.length == before.length + 1 && end - start == 1 && after[start].let { it.isLetterOrDigit() || it == '_' } -> Kind.TYPE
            after.length == before.length - 1 && end == start -> Kind.DELETE
            else -> Kind.OTHER
        }
    }
}
