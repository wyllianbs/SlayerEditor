package com.slayereditor.app.ui.editor

import android.content.ClipboardManager
import android.content.Context
import com.slayereditor.app.ui.copyText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextFieldColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.withStyle

/**
 * True inside a [KeyboardSuppressionProvider] that hides the screen keyboard (the lock
 * button in the toolbar). Text fields read it through [LockableOutlinedTextField].
 */
val LocalScreenKeyboardLocked = compositionLocalOf { false }

/**
 * The locked behavior shared by the lockable fields: the field is read-only, so no input
 * session (and no keyboard) is ever started, and the keys of a physical keyboard are
 * applied here instead, dead keys included. Only the caret/selection is state; the text
 * always comes from [value], so nothing is written while composing.
 */
private class LockedField(initialEnd: Int) {
    var selection by mutableStateOf(TextRange(initialEnd))
    var focused by mutableStateOf(false)
    val deadKeys = DeadKeys()

    // Keys can arrive faster than the field recomposes: each one edits the text the
    // previous one produced. Plain fields (not state): reading or writing them in
    // composition triggers nothing.
    private var seenText: String? = null
    private var liveText = ""

    /** Takes [text] from the owner when it changed there (typed elsewhere, cleared...). */
    fun sync(text: String) {
        if (text != seenText) { seenText = text; liveText = text }
    }

    fun value(text: String) = TextFieldValue(text, TextRange(selection.start.coerceIn(0, text.length), selection.end.coerceIn(0, text.length)))

    /** The text and caret as of the last key, for the next key. */
    fun live() = value(liveText)

    /** Records [next] and returns whether its text differs from the one before. */
    fun accept(next: TextFieldValue): Boolean {
        selection = next.selection
        if (next.text == liveText) return false
        liveText = next.text
        return true
    }
}

@Composable
private fun rememberLockedField(value: String) = remember { LockedField(value.length) }

private fun Modifier.lockedKeys(
    field: LockedField,
    singleLine: Boolean,
    context: Context,
    onEnter: (() -> Unit)?,
    apply: (TextFieldValue) -> Unit,
): Modifier = onFocusChanged { field.focused = it.isFocused }
    .onPreviewKeyEvent { event ->
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        if (singleLine && onEnter != null && (event.key == Key.Enter || event.key == Key.NumPadEnter)) {
            onEnter(); return@onPreviewKeyEvent true
        }
        val r = LockedKeys.handle(
            field.live(), event.key, event.isCtrlPressed, event.isShiftPressed, singleLine,
            (event.nativeKeyEvent as? android.view.KeyEvent)?.unicodeChar ?: 0, field.deadKeys,
            clipboard = {
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
            },
            copy = { text ->
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.copyText("text", text)
            },
        ) ?: return@onPreviewKeyEvent false
        apply(r)
        true
    }

/**
 * An OutlinedTextField that never opens the screen keyboard while it is locked, not
 * even for a moment: the same approach as the code editor and the terminal (see
 * [LockedField]). A read-only field draws no caret, so a bar is drawn at the caret.
 *
 * Unlocked, it is a plain OutlinedTextField. Hiding the keyboard after it opened (what
 * these fields used to rely on) made it flash.
 */
@Composable
fun LockableOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = LocalTextStyle.current,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    minLines: Int = 1,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    shape: Shape = OutlinedTextFieldDefaults.shape,
    colors: TextFieldColors = OutlinedTextFieldDefaults.colors(),
) {
    if (!LocalScreenKeyboardLocked.current) {
        OutlinedTextField(
            value = value, onValueChange = onValueChange, modifier = modifier, textStyle = textStyle,
            label = label, placeholder = placeholder, leadingIcon = leadingIcon, trailingIcon = trailingIcon,
            singleLine = singleLine, maxLines = maxLines, minLines = minLines,
            keyboardOptions = keyboardOptions, shape = shape, colors = colors,
        )
        return
    }
    val context = LocalContext.current
    val field = rememberLockedField(value)
    val barColor = colors.cursorColor.takeIf { it != Color.Unspecified }
        ?: textStyle.color.takeIf { it != Color.Unspecified } ?: Color.Gray
    field.sync(value)
    val apply = { next: TextFieldValue ->
        if (field.accept(next)) onValueChange(next.text)
    }
    val shown = field.value(value)
    OutlinedTextField(
        value = shown,
        onValueChange = apply, // taps and drags move the caret / selection
        readOnly = true,
        modifier = modifier.lockedKeys(field, singleLine, context, onEnter = null, apply = apply),
        textStyle = textStyle,
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        singleLine = singleLine,
        maxLines = maxLines,
        minLines = minLines,
        keyboardOptions = keyboardOptions,
        shape = shape,
        colors = colors,
        visualTransformation = if (field.focused && shown.selection.collapsed) CaretBar(shown.selection.end, barColor) else VisualTransformation.None,
    )
}

/**
 * A BasicTextField (single line, e.g. the find bar) with the same lock behavior as
 * [LockableOutlinedTextField]. [onEnter] runs for Enter / the keyboard's action key.
 */
@Composable
fun LockableBasicTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    textStyle: TextStyle = TextStyle.Default,
    cursorBrush: Brush = SolidColor(Color.Black),
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    onEnter: (() -> Unit)? = null,
) {
    val actions = KeyboardActions(onAny = { onEnter?.invoke() })
    if (!LocalScreenKeyboardLocked.current) {
        BasicTextField(
            value = value, onValueChange = onValueChange, singleLine = true, textStyle = textStyle,
            cursorBrush = cursorBrush, keyboardOptions = keyboardOptions, keyboardActions = actions, modifier = modifier,
        )
        return
    }
    val context = LocalContext.current
    val field = rememberLockedField(value)
    field.sync(value)
    val apply = { next: TextFieldValue ->
        if (field.accept(next)) onValueChange(next.text)
    }
    val shown = field.value(value)
    val barColor = (cursorBrush as? SolidColor)?.value ?: textStyle.color.takeIf { it != Color.Unspecified } ?: Color.Gray
    BasicTextField(
        value = shown,
        onValueChange = apply,
        readOnly = true,
        singleLine = true,
        textStyle = textStyle,
        keyboardOptions = keyboardOptions,
        modifier = modifier.lockedKeys(field, singleLine = true, context, onEnter, apply),
        visualTransformation = if (field.focused && shown.selection.collapsed) CaretBar(shown.selection.end, barColor) else VisualTransformation.None,
    )
}

/** Shows a caret bar at [caret], since a read-only field draws none. */
private class CaretBar(private val caret: Int, private val color: Color) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val at = caret.coerceIn(0, text.length)
        val shown = buildAnnotatedString {
            append(text.subSequence(0, at))
            withStyle(SpanStyle(color = color)) { append(BAR) }
            append(text.subSequence(at, text.length))
        }
        return TransformedText(shown, object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int = if (offset <= at) offset else offset + 1
            override fun transformedToOriginal(offset: Int): Int = if (offset <= at) offset else offset - 1
        })
    }

    override fun equals(other: Any?) = other is CaretBar && other.caret == caret && other.color == color
    override fun hashCode() = caret * 31 + color.hashCode()

    private companion object {
        const val BAR = "▏"
    }
}

/** The key handling of a locked field (pure; see LockedKeysTest). */
object LockedKeys {
    /**
     * The field after a key press, or null when the key is not for the field (Tab,
     * Escape, an unknown key): it then goes on to focus navigation and the dialog.
     */
    fun handle(
        v: TextFieldValue,
        key: Key,
        ctrl: Boolean,
        shift: Boolean,
        singleLine: Boolean,
        unicodeChar: Int,
        deadKeys: DeadKeys,
        clipboard: () -> String?,
        copy: (String) -> Unit,
    ): TextFieldValue? {
        val text = v.text
        val start = minOf(v.selection.start, v.selection.end)
        val end = maxOf(v.selection.start, v.selection.end)
        val caret = v.selection.end
        fun replace(insert: String) = TextFieldValue(text.substring(0, start) + insert + text.substring(end), TextRange(start + insert.length))
        fun move(to: Int): TextFieldValue {
            val t = to.coerceIn(0, text.length)
            return v.copy(selection = if (shift) TextRange(v.selection.start, t) else TextRange(t))
        }
        if (ctrl) {
            return when (key) {
                Key.A -> v.copy(selection = TextRange(0, text.length))
                Key.C -> { if (end > start) copy(text.substring(start, end)); v }
                Key.X -> { if (end > start) { copy(text.substring(start, end)); replace("") } else v }
                Key.V -> clipboard()?.let { clip -> replace(if (singleLine) clip.replace('\n', ' ') else clip) } ?: v
                else -> null
            }
        }
        return when (key) {
            Key.DirectionLeft -> if (!shift && end > start) v.copy(selection = TextRange(start)) else move(caret - 1)
            Key.DirectionRight -> if (!shift && end > start) v.copy(selection = TextRange(end)) else move(caret + 1)
            Key.MoveHome, Key.DirectionUp -> move(if (singleLine) 0 else text.lastIndexOf('\n', caret - 1) + 1)
            Key.MoveEnd, Key.DirectionDown -> move(if (singleLine) text.length else text.indexOf('\n', caret).let { if (it < 0) text.length else it })
            Key.Backspace -> when {
                end > start -> replace("")
                start > 0 -> TextFieldValue(text.removeRange(start - 1, start), TextRange(start - 1))
                else -> v
            }
            Key.Delete -> when {
                end > start -> replace("")
                start < text.length -> TextFieldValue(text.removeRange(start, start + 1), TextRange(start))
                else -> v
            }
            Key.Enter, Key.NumPadEnter -> if (singleLine) null else replace("\n")
            Key.Tab, Key.Escape -> null
            else -> {
                if (unicodeChar == 0) return null
                // A dead key (´ ~ ^) waits for the next letter: consumed, nothing typed yet.
                deadKeys.feed(unicodeChar)?.let { replace(it) } ?: v
            }
        }
    }
}
