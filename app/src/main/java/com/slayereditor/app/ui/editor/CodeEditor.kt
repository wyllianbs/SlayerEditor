package com.slayereditor.app.ui.editor

import android.app.Activity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.isCtrlPressed as isKeyCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalTextToolbar
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PlatformImeOptions
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import com.slayereditor.app.data.Language
import com.slayereditor.app.engine.lsp.LspCompletion
import com.slayereditor.app.engine.lsp.LspDiagnostic
import com.slayereditor.app.engine.lsp.LspText
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.ui.Alignment
import com.slayereditor.app.ui.theme.SlayerTheme
import kotlinx.coroutines.delay

/** The lock state the last editor saw (see the keyboard effect in [CodeEditor]). */
private var lastKeyboardEnabled: Boolean? = null

/** The editor's text as of the last edit it emitted, or the newer value its owner passed in. */
private class LiveValue(var current: TextFieldValue) {
    private var seen = current
    fun sync(value: TextFieldValue) {
        if (value != seen) { seen = value; current = value }
    }
}

@Composable
fun CodeEditor(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    language: Language,
    fontSize: Float,
    fontFamily: FontFamily,
    onFontSizeChange: (Float) -> Unit,
    isKeyboardEnabled: Boolean = false,
    hideAssistantBar: Boolean = true,
    showLineNumbers: Boolean = true,
    wordWrap: Boolean = false,
    editorCursorBlink: Boolean = true,
    codeCompletionEnabled: Boolean = true,
    autoClosingPairsEnabled: Boolean = true,
    codeFoldingEnabled: Boolean = true,
    bracketMatchingEnabled: Boolean = true,
    tabSize: Int = 4,
    /** LSP diagnostics of this document (empty when no language server runs). */
    diagnostics: List<LspDiagnostic> = emptyList(),
    /** Asks the language server for completions at an offset; null without LSP. */
    requestCompletion: (suspend (String, Int) -> List<LspCompletion>)? = null,
    /** Characters after which the server completes without a typed prefix (e.g. "."). */
    completionTriggers: () -> Set<String> = { emptySet() },
    modifier: Modifier = Modifier,
) {
    val colors = SlayerTheme.colors
    val indentUnit = " ".repeat(tabSize)
    // Keys from a physical keyboard can arrive faster than the editor recomposes: each
    // one must edit the text the previous one produced, not the last composed value.
    val live = remember { LiveValue(value) }
    live.sync(value)
    val emit: (TextFieldValue) -> Unit = { live.current = it; onValueChange(it) }
    val highlighter = remember(colors) { SyntaxHighlighter(colors) }
    // ── Code folding: which blocks are collapsed, and how real positions map to shown ones ──
    val foldState = remember { FoldState() }
    var foldVersion by remember { mutableIntStateOf(0) }
    val foldingOn = codeFoldingEnabled && CodeFolding.supports(language)
    val foldView = remember(value.text, value.selection, foldVersion, foldingOn, language) {
        foldState.update(value.text, language, value.selection.start, value.selection.end, foldingOn)
    }
    val highlightTransformation = remember(highlighter, language, foldView) {
        SyntaxHighlightTransformation(highlighter, language, foldView)
    }
    // Real text position -> position in the displayed (folded) text, for drawing on the layout.
    fun shown(offset: Int): Int = foldView.toTransformed(offset.coerceIn(0, value.text.length))

    // The matching bracket pair to highlight when the caret sits next to a bracket.
    val bracketPair = remember(value.text, value.selection, language, bracketMatchingEnabled) {
        if (!bracketMatchingEnabled || !value.selection.collapsed) null
        else BracketMatch.match(value.text, value.selection.end, language)
    }

    fun toggleFold(headerLine: Int) {
        val region = foldView.regions.firstOrNull { it.headerLine == headerLine } ?: return
        if (headerLine !in foldView.folded) {
            // Folding over the caret: park it at the end of the header line, so it is
            // neither hidden nor typing into the collapsed text.
            val cur = live.current
            val s = cur.selection
            if ((s.start > region.hideStart && s.start < region.hideEnd) || (s.end > region.hideStart && s.end < region.hideEnd)) {
                emit(cur.copy(selection = TextRange(region.hideStart)))
            }
        }
        foldState.toggle(headerLine)
        foldVersion++
    }
    val verticalScroll = rememberScrollState()
    val horizontalScroll = rememberScrollState()
    val view = LocalView.current
    val context = LocalContext.current
    val focusRequester = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current

    // Pinch zoom, accumulated unrounded over the gesture (see PinchZoom).
    val pinch = remember { PinchZoom().apply { reset(fontSize) } }
    val zoomState = rememberTransformableState { _, zoomChange, _, _ ->
        onFontSizeChange(pinch.apply(zoomChange))
    }
    // Between gestures, start from the size in use (the slider may have changed it).
    LaunchedEffect(zoomState.isTransformInProgress, fontSize) {
        if (!zoomState.isTransformInProgress) pinch.reset(fontSize)
    }
    // Ctrl + mouse wheel zoom (see WheelZoom), starting from the size in use.
    val wheelZoom = remember { WheelZoom() }
    SideEffect { wheelZoom.sync(fontSize) }
    val currentOnFontSizeChange by rememberUpdatedState(onFontSizeChange)

    // Helper: Finds indentation of the line containing the character at index
    fun getIndentationOfLineAt(text: String, index: Int): String {
        val lineStart = text.lastIndexOf('\n', index - 1).let { if (it < 0) 0 else it + 1 }
        val line = text.substring(lineStart, index)
        return line.takeWhile { it == ' ' || it == '\t' }
    }

    // Helper: Finds matching opening bracket
    fun findOpener(text: String, closePos: Int, openChar: Char, closeChar: Char): Int {
        var depth = 1
        for (i in closePos - 2 downTo 0) {
            if (text[i] == closeChar) depth++
            else if (text[i] == openChar) {
                depth--
                if (depth == 0) return i
            }
        }
        return -1
    }

    var textLayout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var editorWidthPx by remember { mutableIntStateOf(0) }
    // The whole text field, as large as the file: what lies over it is sized from here.
    var fieldSize by remember { mutableStateOf(IntSize.Zero) }
    val deadKeys = remember { DeadKeys() }
    var isFocused by remember { mutableStateOf(false) }

    // ── Completion: language server items first, then words from the file ──
    val cursorOffset = value.selection.end.coerceIn(0, value.text.length)
    val wordStart = remember(value.text, cursorOffset) {
        var start = cursorOffset - 1
        while (start >= 0 && (value.text[start].isLetterOrDigit() || value.text[start] == '_')) start--
        start + 1
    }
    val prefix = value.text.substring(wordStart, cursorOffset)
    val currentWord = if (prefix.length >= 2) prefix else ""

    val wordSuggestions = remember(currentWord, value.text) {
        if (currentWord.length < 2) emptyList()
        else {
            // Count how often each identifier appears; words the user already uses a
            // lot are the likeliest next pick, so they rank first (then by length).
            val freq = HashMap<String, Int>()
            val wordRegex = Regex("""\b[a-zA-Z_]\w{2,}\b""")
            // This runs on every key: in a big file only the text around the caret is
            // scanned, which is also where the likeliest words are.
            val text = value.text
            val from = (cursorOffset - SUGGESTION_SCAN / 2).coerceAtLeast(0)
            val to = (from + SUGGESTION_SCAN).coerceAtMost(text.length)
            wordRegex.findAll(text.subSequence(from, to)).forEach { m -> freq[m.value] = (freq[m.value] ?: 0) + 1 }
            val candidates = HashSet<String>(freq.keys)
            candidates.addAll(language.keywords)
            candidates.addAll(language.types)
            candidates.remove(currentWord)
            candidates.filter { it.startsWith(currentWord, ignoreCase = true) }
                .sortedWith(compareByDescending<String> { freq[it] ?: 0 }.thenBy { it.length })
                .take(6)
        }
    }

    var lspItems by remember { mutableStateOf<List<LspCompletion>>(emptyList()) }
    LaunchedEffect(value.text, cursorOffset, codeCompletionEnabled) {
        val request = requestCompletion
        if (request == null || !codeCompletionEnabled) { lspItems = emptyList(); return@LaunchedEffect }
        val triggered = completionTriggers().any { t -> wordStart >= t.length && value.text.startsWith(t, wordStart - t.length) }
        if (prefix.isEmpty() && !triggered) { lspItems = emptyList(); return@LaunchedEffect }
        delay(200) // typing fast restarts this effect; only ask once the user pauses
        lspItems = request(value.text, cursorOffset)
    }

    val completionItems = remember(lspItems, wordSuggestions, prefix) {
        val fromServer = lspItems.filter {
            prefix.isEmpty() || it.label.startsWith(prefix, ignoreCase = true) || it.insertText.startsWith(prefix, ignoreCase = true)
        }.take(8)
        val seen = fromServer.map { it.insertText }.toSet()
        fromServer + wordSuggestions.filter { it !in seen }
            .map { LspCompletion(label = it, insertText = it, detail = null, replaceStart = null) }
            .take((8 - fromServer.size).coerceAtLeast(0))
    }

    // Hidden after a pick until the user types something else.
    var showCompletions by remember { mutableStateOf(true) }
    var acceptedText by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(value.text) { if (value.text != acceptedText) showCompletions = true }
    val completionVisible = codeCompletionEnabled && showCompletions && completionItems.isNotEmpty() && isFocused

    // Keep the caret visible: scroll when the selection moves off-screen (find
    // navigation, arrow keys). Uses the layout's cursor rect and the viewport size.
    // Only a caret move scrolls: folding or opening a block (a new layout, same caret)
    // must not jump to a caret the user scrolled away from.
    val scrolledForCaret = remember { intArrayOf(-1) }
    LaunchedEffect(value.selection.end, textLayout) {
        val layout = textLayout ?: return@LaunchedEffect
        if (scrolledForCaret[0] == value.selection.end) return@LaunchedEffect
        // A layout from before a fold change would give the wrong spot; wait for the next one.
        if (layout.layoutInput.text.length != shown(value.text.length)) return@LaunchedEffect
        scrolledForCaret[0] = value.selection.end
        val off = shown(value.selection.end).coerceIn(0, layout.layoutInput.text.length)
        val rect = try { layout.getCursorRect(off) } catch (_: Exception) { return@LaunchedEffect }
        val vpH = verticalScroll.viewportSize
        if (vpH > 0) {
            val top = rect.top.toInt()
            val bottom = rect.bottom.toInt()
            when {
                top < verticalScroll.value -> verticalScroll.animateScrollTo(top)
                bottom > verticalScroll.value + vpH -> verticalScroll.animateScrollTo((bottom - vpH).coerceAtLeast(0))
            }
        }
        if (!wordWrap) {
            val vpW = horizontalScroll.viewportSize
            if (vpW > 0) {
                val left = rect.left.toInt()
                val right = rect.right.toInt()
                when {
                    left < horizontalScroll.value -> horizontalScroll.animateScrollTo((left - 40).coerceAtLeast(0))
                    right > horizontalScroll.value + vpW -> horizontalScroll.animateScrollTo((right - vpW + 40).coerceAtLeast(0))
                }
            }
        }
    }

    fun acceptCompletion(item: LspCompletion) {
        // From the live text: a pick (Tab) right after fast typing keeps those keys.
        val cur = live.current
        val caret = cur.selection.end.coerceIn(0, cur.text.length)
        var start = caret
        while (start > 0 && (cur.text[start - 1].isLetterOrDigit() || cur.text[start - 1] == '_')) start--
        start = (item.replaceStart ?: start).coerceIn(0, caret)
        val newText = cur.text.substring(0, start) + item.insertText + cur.text.substring(caret)
        acceptedText = newText
        showCompletions = false
        emit(cur.copy(text = newText, selection = TextRange(start + item.insertText.length)))
    }

    val handleValueChange: (TextFieldValue) -> Unit = { newValue ->
        val oldText = live.current.text
        val rawText = newValue.text
        val selection = newValue.selection
        val cursor = selection.start

        // Only what was just typed or pasted is looked at: tabs already in the file (a
        // tab inside a string, alignment) must stay tabs.
        val (insStart, insEnd) = EditOps.insertedRange(oldText, rawText)
        val expanded = if (insEnd > insStart) Indentation.expandInsertedTabs(rawText, insStart, insEnd, cursor, tabSize) else null
        val stepped = if (autoClosingPairsEnabled) EditOps.stepOverCloser(oldText, rawText, cursor) else null
        val unpaired = if (autoClosingPairsEnabled && live.current.selection.collapsed && live.current.selection.start == cursor + 1 && selection.collapsed)
            EditOps.deleteEmptyPair(oldText, rawText, cursor) else null
        if (expanded != null && expanded.text != rawText) {
            emit(newValue.copy(
                text = expanded.text,
                selection = TextRange(expanded.caret)
            ))
        } else if (stepped != null) {
            // ")" typed before a ")" moves past it instead of doubling it.
            emit(newValue.copy(text = stepped, selection = TextRange(cursor)))
        } else if (unpaired != null) {
            // Backspace inside an empty "()" removes both, undoing the auto-close.
            emit(newValue.copy(text = unpaired, selection = TextRange(cursor)))
        } else {
            val newText = rawText
            // AUTO-INDENT on ENTER
            if (newText.length == oldText.length + 1 && cursor > 0 && newText[cursor - 1] == '\n') {
                val prevIndent = getIndentationOfLineAt(newText, cursor - 1)
                val lineStart = newText.lastIndexOf('\n', cursor - 2).let { if (it < 0) 0 else it + 1 }
                val prevLine = newText.substring(lineStart, cursor - 1).trim()
                
                var extra = ""
                if (prevLine.endsWith('{') || prevLine.endsWith(':') || prevLine.endsWith('[') || prevLine.endsWith('(')) {
                    extra = indentUnit
                }
                
                val indent = prevIndent + extra
                if (indent.isNotEmpty()) {
                    emit(newValue.copy(
                        text = newText.substring(0, cursor) + indent + newText.substring(cursor),
                        selection = TextRange(cursor + indent.length)
                    ))
                } else emit(newValue)
            } 
            // AUTO-OUTDENT on BLOCK CLOSE (}, ], ))
            else if (newText.length == oldText.length + 1 && cursor > 0 && (newText[cursor - 1] == '}' || newText[cursor - 1] == ']' || newText[cursor - 1] == ')')) {
                val char = newText[cursor - 1]
                val opener = when(char) { '}' -> '{'; ']' -> '['; else -> '(' }
                
                val lineStart = newText.lastIndexOf('\n', cursor - 2).let { if (it < 0) 0 else it + 1 }
                val currentLinePrefix = newText.substring(lineStart, cursor - 1)
                
                // If the closing char is the first non-ws char on its line
                if (currentLinePrefix.isBlank()) {
                    val openerIdx = findOpener(newText, cursor, opener, char)
                    if (openerIdx != -1) {
                        val targetIndent = getIndentationOfLineAt(newText, openerIdx)
                        emit(newValue.copy(
                            text = newText.substring(0, lineStart) + targetIndent + char + newText.substring(cursor),
                            selection = TextRange(lineStart + targetIndent.length + 1)
                        ))
                    } else emit(newValue)
                } else emit(newValue)
            }
            // AUTO-CLOSING PAIRS
            else if (autoClosingPairsEnabled && newText.length == oldText.length + 1 && cursor > 0) {
                val typed = newText[cursor - 1]
                val closing = when (typed) {
                    '(' -> ')'; '{' -> '}'; '[' -> ']'
                    '"' -> '"'; '\'' -> '\''
                    else -> null
                }
                // An apostrophe ("don't") or a Rust lifetime ('a) gets no closing quote. Typing
                // over an existing closing quote still steps over it (handled below).
                val stepsOver = cursor < newText.length && newText[cursor] == typed
                if (closing != null && typed == '\'' && !stepsOver && !EditOps.autoClosesSingleQuote(newText, cursor - 1, language)) {
                    emit(newValue)
                } else if (closing != null) {
                    val afterCursor = if (cursor < newText.length) newText[cursor] else null
                    val skip = (typed == '"' || typed == '\'') && afterCursor == typed && cursor < newText.length
                    if (skip) {
                        emit(newValue.copy(
                            text = oldText,
                            selection = TextRange(cursor)
                        ))
                    } else {
                        emit(newValue.copy(
                            text = newText.substring(0, cursor) + closing + newText.substring(cursor),
                            selection = TextRange(cursor)
                        ))
                    }
                } else {
                    emit(newValue)
                }
            } else {
                emit(newValue)
            }
        }
    }

    val keyboardController = LocalSoftwareKeyboardController.current
    // Fold taps in the gutter (see the editor's Row): the gutter's width, and what a tap at
    // a height of the text does with the layout and folds of now.
    var gutterWidthPx by remember { mutableIntStateOf(0) }
    val topPaddingPx = with(LocalDensity.current) { 4.dp.toPx() }
    val currentGutterTap by rememberUpdatedState { y: Float ->
        val layout = textLayout?.takeIf { it.layoutInput.text.length == shown(value.text.length) }
        if (foldingOn && layout != null) {
            val line = gutterLineAt(layout, CodeFolding.lineStarts(value.text), { foldView.toOriginal(it) }, y - topPaddingPx)
            if (line >= 0 && foldView.regions.any { it.headerLine == line }) toggleFold(line)
        }
    }
    // Gestures outlive recompositions: they call the handler of now (on the live text).
    val currentHandleValueChange by rememberUpdatedState(handleValueChange)

    LaunchedEffect(isKeyboardEnabled) {
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        val activity = context as? Activity
        // The editor is recreated for every tab: only a change of the lock (unlocking it)
        // opens the keyboard, not switching tabs or starting the app.
        val changed = lastKeyboardEnabled != null && lastKeyboardEnabled != isKeyboardEnabled
        lastKeyboardEnabled = isKeyboardEnabled
        if (isKeyboardEnabled) {
            activity?.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED)
            if (changed) {
                focusRequester.requestFocus()
                delay(100)
                keyboardController?.show()
            }
        } else {
            keyboardController?.hide()
            imm.hideSoftInputFromWindow(view.windowToken, 0)
            activity?.window?.let { w ->
                w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                WindowCompat.getInsetsController(w, view).hide(WindowInsetsCompat.Type.ime())
            }
            delay(200)
            keyboardController?.hide()
            imm.hideSoftInputFromWindow(view.windowToken, 0)
        }
    }

    val selectionColors = TextSelectionColors(
        handleColor = colors.primary,
        backgroundColor = colors.primary.copy(alpha = 0.3f)
    )

    CompositionLocalProvider(
        LocalTextSelectionColors provides selectionColors,
        LocalTextToolbar provides if (hideAssistantBar) EmptyTextToolbar else LocalTextToolbar.current
    ) {
        Box(
            modifier = modifier
                // Found by the emulator tests (testTagsAsResourceId is set at the app's root).
                .testTag("editor")
                .background(colors.editorBackground)
                .transformable(state = zoomState)
                // Ctrl + mouse wheel: font size, one point per notch. Taken in the
                // Initial pass, before the scroll containers inside see the wheel.
                .pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.type != PointerEventType.Scroll || !event.keyboardModifiers.isCtrlPressed) continue
                            // Compose reports wheel up as a negative y.
                            val amount = -event.changes.sumOf { it.scrollDelta.y.toDouble() }.toFloat()
                            event.changes.forEach { it.consume() }
                            if (amount != 0f) wheelZoom.add(amount)?.let { currentOnFontSizeChange(it) }
                        }
                    }
                }
                .onPreviewKeyEvent { keyEvent ->
                    // Keys handled here directly, so a USB/Bluetooth keyboard works with the screen keyboard locked.
                    if (keyEvent.type == KeyEventType.KeyDown) {
                        val cur = live.current
                        val text = cur.text
                        val selection = cur.selection
                        val shift = keyEvent.isShiftPressed
                        fun move(pos: Int) {
                            // Step over a folded block instead of landing (and opening it) inside.
                            val clamped = foldView.skipHidden(pos.coerceIn(0, text.length), forward = pos > selection.end)
                            val newSel = if (shift) {
                                val anchor = if (selection.start != selection.end) selection.start else selection.end
                                TextRange(anchor, clamped)
                            } else {
                                TextRange(clamped)
                            }
                            handleValueChange(cur.copy(selection = newSel))
                        }

                        when (keyEvent.key) {
                            // Ctrl jumps a word; without Shift a selection collapses to its edge first.
                            Key.DirectionLeft -> {
                                when {
                                    keyEvent.isKeyCtrlPressed -> move(EditOps.wordLeft(text, selection.end))
                                    !shift && !selection.collapsed -> handleValueChange(cur.copy(selection = TextRange(selection.min)))
                                    else -> move(selection.end - 1)
                                }
                                true
                            }
                            Key.DirectionRight -> {
                                when {
                                    keyEvent.isKeyCtrlPressed -> move(EditOps.wordRight(text, selection.end))
                                    !shift && !selection.collapsed -> handleValueChange(cur.copy(selection = TextRange(selection.max)))
                                    else -> move(selection.end + 1)
                                }
                                true
                            }
                            Key.DirectionUp -> {
                                val lineStart = text.lastIndexOf('\n', selection.end - 1) + 1
                                if (lineStart > 0) {
                                    val prevLineStart = text.lastIndexOf('\n', lineStart - 2).let { if (it < 0) 0 else it + 1 }
                                    val col = selection.end - lineStart
                                    val prevLineEnd = lineStart - 1
                                    move(prevLineStart + col.coerceAtMost(prevLineEnd - prevLineStart))
                                } else move(0)
                                true
                            }
                            Key.DirectionDown -> {
                                val lineStart = text.lastIndexOf('\n', selection.end - 1) + 1
                                val lineEnd = text.indexOf('\n', selection.end).let { if (it < 0) text.length else it }
                                if (lineEnd < text.length) {
                                    val nextLineStart = lineEnd + 1
                                    val nextLineEnd = text.indexOf('\n', nextLineStart).let { if (it < 0) text.length else it }
                                    val col = selection.end - lineStart
                                    move(nextLineStart + col.coerceAtMost(nextLineEnd - nextLineStart))
                                } else move(text.length)
                                true
                            }
                            Key.Escape -> {
                                if (completionVisible) { showCompletions = false; true } else false
                            }
                            Key.Enter -> {
                                val cursor = selection.end
                                handleValueChange(cur.copy(text = text.substring(0, cursor) + "\n" + text.substring(cursor), selection = TextRange(cursor + 1)))
                                true
                            }
                            Key.Backspace -> {
                                if (selection.start != selection.end) {
                                    val start = minOf(selection.start, selection.end)
                                    val end = maxOf(selection.start, selection.end)
                                    handleValueChange(cur.copy(text = text.substring(0, start) + text.substring(end), selection = TextRange(start)))
                                } else {
                                    val cursor = selection.end
                                    if (cursor > 0) {
                                        handleValueChange(cur.copy(text = text.substring(0, cursor - 1) + text.substring(cursor), selection = TextRange(cursor - 1)))
                                    }
                                }
                                true
                            }
                            Key.Delete -> {
                                if (selection.start != selection.end) {
                                    val start = minOf(selection.start, selection.end)
                                    val end = maxOf(selection.start, selection.end)
                                    handleValueChange(cur.copy(text = text.substring(0, start) + text.substring(end), selection = TextRange(start)))
                                } else {
                                    val cursor = selection.end
                                    if (cursor < text.length) {
                                        handleValueChange(cur.copy(text = text.substring(0, cursor) + text.substring(cursor + 1), selection = TextRange(cursor)))
                                    }
                                }
                                true
                            }
                            Key.Tab -> {
                                if (completionVisible) {
                                    acceptCompletion(completionItems.first())
                                    return@onPreviewKeyEvent true
                                }
                                val multiLine = !selection.collapsed && text.substring(selection.min, selection.max).contains('\n')
                                if (shift || multiLine) {
                                    // Tab / Shift+Tab indent or outdent every selected line.
                                    val r = EditOps.indentLines(text, selection.start, selection.end, indentUnit, outdent = shift)
                                    handleValueChange(cur.copy(text = r.text, selection = TextRange(r.start, r.end)))
                                } else {
                                    val start = selection.min
                                    handleValueChange(cur.copy(text = text.substring(0, start) + indentUnit + text.substring(selection.max), selection = TextRange(start + indentUnit.length)))
                                }
                                true
                            }
                            else -> {
                                val nativeEvent = keyEvent.nativeKeyEvent as? android.view.KeyEvent
                                // Ctrl+V/C/X are app-wide shortcuts (SlayerEditorApp), handled before this.
                                if (!isKeyboardEnabled) {
                                    val unicodeChar = nativeEvent?.unicodeChar ?: 0
                                    if (unicodeChar != 0) {
                                        // A dead key (´ ~ ^) waits to be composed with the next letter.
                                        val ch = deadKeys.feed(unicodeChar) ?: return@onPreviewKeyEvent true
                                        val cursor = selection.end
                                        val start = minOf(selection.start, selection.end)
                                        val end = maxOf(selection.start, selection.end)
                                        handleValueChange(cur.copy(
                                            text = text.substring(0, start) + ch + text.substring(end),
                                            selection = TextRange(start + ch.length)
                                        ))
                                        true
                                    } else false
                                } else false
                            }
                        }
                    } else false
                }
                .pointerInput(isKeyboardEnabled) {
                    detectTapGestures {
                        focusRequester.requestFocus()
                        if (isKeyboardEnabled) {
                            // A tap in the empty part of the editor opens the keyboard (never closes it).
                            keyboardController?.show()
                        } else {
                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                            imm.hideSoftInputFromWindow(view.windowToken, 0)
                            (context as? Activity)?.window?.let { w ->
                                WindowCompat.getInsetsController(w, view).hide(WindowInsetsCompat.Type.ime())
                            }
                        }
                    }
                }
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(verticalScroll)
                    // A tap in the gutter's column folds or unfolds the block whose header
                    // row it hits. Taken here: the gutter's canvas has no height of its own
                    // in this scroll (taps never reached it), while this row is as tall as
                    // the text. Taps on the text are consumed by the text field first.
                    .pointerInput(Unit) {
                        detectTapGestures { pos -> if (pos.x < gutterWidthPx) currentGutterTap(pos.y) }
                    },
            ) {
                if (showLineNumbers || foldingOn) {
                    val lineSeverity = remember(diagnostics) {
                        buildMap<Int, Int> {
                            diagnostics.forEach { d ->
                                for (line in d.startLine..d.endLine) put(line, minOf(get(line) ?: 4, d.severity))
                            }
                        }
                    }
                    val foldMarkers = remember(foldView) {
                        if (!foldingOn) null else foldView.regions.associate { it.headerLine to (it.headerLine in foldView.folded) }
                    }
                    LineNumbers(
                        text = value.text,
                        fontSize = fontSize,
                        fontFamily = fontFamily,
                        layout = textLayout?.takeIf { it.layoutInput.text.length == shown(value.text.length) },
                        original = { foldView.toOriginal(it) },
                        topPadding = 4.dp,
                        scroll = { verticalScroll.value },
                        viewport = { verticalScroll.viewportSize },
                        lineSeverity = lineSeverity,
                        showNumbers = showLineNumbers,
                        foldMarkers = foldMarkers,
                        modifier = Modifier
                            .onSizeChanged { gutterWidthPx = it.width }
                            .fillMaxHeight().background(colors.editorBackground).padding(start = 8.dp, end = if (foldingOn) 2.dp else 8.dp),
                    )
                }

                Box(modifier = Modifier.weight(1f).onSizeChanged { editorWidthPx = it.width.coerceAtMost(horizontalScroll.viewportSize.takeIf { v -> v > 0 } ?: it.width) }
                    .then(if (!wordWrap) Modifier.horizontalScroll(horizontalScroll) else Modifier)) {
                        NoSuggestionsIme(enabled = hideAssistantBar) {
                        BasicTextField(
                            value = value,
                            onValueChange = handleValueChange,
                            readOnly = !isKeyboardEnabled,
                            textStyle = TextStyle(color = colors.text, fontSize = fontSize.sp, fontFamily = fontFamily, lineHeight = (fontSize * 1.5f).sp),
                            cursorBrush = SolidColor(if (isKeyboardEnabled && editorCursorBlink) colors.primary else Color.Transparent),
                            onTextLayout = { textLayout = it },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Text,
                                autoCorrectEnabled = false,
                                capitalization = KeyboardCapitalization.None,
                                imeAction = ImeAction.None
                            ),
                            visualTransformation = highlightTransformation,
                            modifier = Modifier
                                .onSizeChanged { fieldSize = it }
                                .focusRequester(focusRequester)
                                .onFocusChanged {
                                    isFocused = it.isFocused
                                    if (it.isFocused && isKeyboardEnabled) {
                                        keyboardController?.show()
                                    } else if (it.isFocused && !isKeyboardEnabled) {
                                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                                        keyboardController?.hide()
                                        imm.hideSoftInputFromWindow(view.windowToken, 0)
                                        (context as? Activity)?.window?.let { w ->
                                            w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                                            WindowCompat.getInsetsController(w, view).hide(WindowInsetsCompat.Type.ime())
                                        }
                                        view.post {
                                            keyboardController?.hide()
                                            imm.hideSoftInputFromWindow(view.windowToken, 0)
                                        }
                                    }
                                }
                                .then(if (!wordWrap) Modifier.widthIn(min = 4000.dp) else Modifier)
                                .fillMaxHeight()
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                        }

                        if (!isKeyboardEnabled) {
                            Box(
                                modifier = Modifier
                                    .pointerInput(textLayout) {
                                        detectTapGestures { offset ->
                                            focusRequester.requestFocus()
                                            textLayout?.let { layout ->
                                                val shownPos = layout.getOffsetForPosition(offset)
                                                // Tapping a " … " placeholder opens that block.
                                                val tappedFold = foldView.placeholderAt(shownPos)
                                                if (tappedFold != null) {
                                                    toggleFold(tappedFold.headerLine)
                                                } else {
                                                    // From the live text, like the keys (a tap right after fast typing keeps them).
                                                    val cur = live.current
                                                    val clamped = foldView.toOriginal(shownPos).coerceIn(0, cur.text.length)
                                                    currentHandleValueChange(cur.copy(selection = TextRange(clamped)))
                                                }
                                            }
                                            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                                            imm.hideSoftInputFromWindow(view.windowToken, 0)
                                        }
                                    }
                                    // Dragging (finger or mouse) selects text, as in the unlocked editor.
                                    .pointerInput(textLayout) {
                                        var anchor = 0
                                        fun realAt(pos: Offset): Int? = textLayout?.let { layout ->
                                            foldView.toOriginal(layout.getOffsetForPosition(pos)).coerceIn(0, live.current.text.length)
                                        }
                                        // A drag outlives recompositions: it acts on the live text
                                        // and the handler of now.
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                focusRequester.requestFocus()
                                                anchor = realAt(start) ?: return@detectDragGestures
                                                currentHandleValueChange(live.current.copy(selection = TextRange(anchor)))
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val end = realAt(change.position) ?: return@detectDragGestures
                                                currentHandleValueChange(live.current.copy(selection = TextRange(anchor, end)))
                                            },
                                        )
                                    }
                                    // Last: the gestures above get the size it reports.
                                    .coverText { fieldSize }
                            )
                        }

                        if (!isKeyboardEnabled && isFocused && textLayout != null) {
                            val layout = textLayout!!
                            val layoutTextLen = layout.layoutInput.text.length
                            val cursorColor = colors.primary
                            val cursorOffset = shown(value.selection.end).coerceIn(0, layoutTextLen)
                            val cursorRect = try { layout.getCursorRect(cursorOffset) } catch (_: Exception) { null }

                            if (cursorRect != null) {
                                if (editorCursorBlink) {
                                    // On/off twice a second. An infinite animation redrew
                                    // this layer on every frame, 60+ times a second.
                                    var cursorOn by remember { mutableStateOf(true) }
                                    LaunchedEffect(value.selection) {
                                        cursorOn = true // solid right after a move, like other editors
                                        while (true) {
                                            delay(500)
                                            cursorOn = !cursorOn
                                        }
                                    }
                                    val alpha = if (cursorOn) 1f else 0f
                                    Canvas(TextOverlay) {
                                        drawLine(
                                            color = cursorColor.copy(alpha = alpha),
                                            start = Offset(cursorRect.left, cursorRect.top),
                                            end = Offset(cursorRect.left, cursorRect.bottom),
                                            strokeWidth = 2f
                                        )
                                    }
                                } else {
                                    Canvas(TextOverlay) {
                                        drawLine(
                                            color = cursorColor,
                                            start = Offset(cursorRect.left, cursorRect.top),
                                            end = Offset(cursorRect.left, cursorRect.bottom),
                                            strokeWidth = 2f
                                        )
                                    }
                                }
                            }
                        }

                        // Matching-bracket highlight: a box on each delimiter of the pair.
                        if (bracketPair != null && isFocused && textLayout != null) {
                            val layout = textLayout!!
                            val len = layout.layoutInput.text.length
                            val hi = colors.primary
                            Canvas(TextOverlay) {
                                for (off in listOf(bracketPair.first, bracketPair.second)) {
                                    if (foldView.isConcealed(off)) continue
                                    val so = shown(off)
                                    if (so < 0 || so >= len) continue
                                    val r = try { layout.getBoundingBox(so) } catch (_: Exception) { continue }
                                    val radius = androidx.compose.ui.geometry.CornerRadius(3.dp.toPx(), 3.dp.toPx())
                                    drawRoundRect(hi.copy(alpha = 0.22f), r.topLeft, r.size, radius)
                                    drawRoundRect(hi.copy(alpha = 0.9f), r.topLeft, r.size, radius,
                                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
                                }
                            }
                        }

                        if (diagnostics.isNotEmpty() && textLayout != null) {
                            DiagnosticUnderlines(diagnostics, value.text, textLayout!!, ::shown)
                        }

                        if (completionVisible) {
                            val cursorRectComp = textLayout?.let { layout ->
                                try { layout.getCursorRect(shown(cursorOffset).coerceIn(0, layout.layoutInput.text.length)) } catch (_: Exception) { null }
                            }
                            if (cursorRectComp != null) {
                                // Near the right edge the list opens to the left of the caret, inside the editor.
                                val maxLeft = with(LocalDensity.current) { (editorWidthPx.toDp() - 288.dp).coerceAtLeast(0.dp) }
                                val scrollX = if (wordWrap) 0 else horizontalScroll.value
                                Box(
                                    modifier = Modifier
                                        .offset(
                                            x = with(LocalDensity.current) { (cursorRectComp.left.toDp() + 8.dp).coerceAtMost(maxLeft + scrollX.toDp()) },
                                            y = with(LocalDensity.current) { cursorRectComp.bottom.toDp() + 4.dp }
                                        )
                                ) {
                                    androidx.compose.material3.Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        shadowElevation = 4.dp,
                                        color = colors.surface,
                                    ) {
                                        Column(modifier = Modifier.widthIn(min = 120.dp, max = 280.dp)) {
                                            completionItems.forEach { item ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .clickable { acceptCompletion(item) }
                                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                                ) {
                                                    Text(
                                                        text = item.label,
                                                        color = colors.text,
                                                        fontSize = (fontSize * 0.85f).sp,
                                                        maxLines = 1,
                                                        modifier = Modifier.weight(1f, fill = false),
                                                    )
                                                    item.detail?.let { detail ->
                                                        Spacer(Modifier.width(8.dp))
                                                        Text(
                                                            text = detail,
                                                            color = colors.textSecondary,
                                                            fontSize = (fontSize * 0.7f).sp,
                                                            maxLines = 1,
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                }
            }

            // Message of the diagnostic on the cursor's line.
            val cursorLine = remember(value.text, cursorOffset) { LspText.offsetToPosition(value.text, cursorOffset).first }
            val lineDiagnostic = diagnostics.filter { cursorLine in it.startLine..it.endLine }.minByOrNull { it.severity }
            if (lineDiagnostic != null) {
                DiagnosticBar(lineDiagnostic, fontSize, Modifier.align(Alignment.BottomStart))
            }
        }
    }
}

/** Wavy underlines under each diagnostic range, drawn over the text layout. */
@Composable
private fun DiagnosticUnderlines(
    diagnostics: List<LspDiagnostic>,
    text: String,
    layout: TextLayoutResult,
    /** Real text position -> position in the displayed (possibly folded) text. */
    shown: (Int) -> Int,
) {
    val textLength = layout.layoutInput.text.length
    Canvas(TextOverlay) {
        val step = 2.dp.toPx()
        val amplitude = 1.5.dp.toPx()
        // Most severe last, so an error stays visible over a whole-line style
        // warning (pycodestyle marks entire lines). A problem inside a folded
        // block lands on its " … ", hinting there is something inside.
        diagnostics.take(MAX_DRAWN_DIAGNOSTICS).sortedByDescending { it.severity }.forEach { d ->
            var start = shown(LspText.positionToOffset(text, d.startLine, d.startChar)).coerceIn(0, textLength)
            var end = shown(LspText.positionToOffset(text, d.endLine, d.endChar)).coerceIn(0, textLength)
            if (end <= start) { // empty range: mark one character
                end = (start + 1).coerceAtMost(textLength)
                if (end <= start) start = (end - 1).coerceAtLeast(0)
            }
            if (end <= start) return@forEach
            val color = DiagnosticColors.forSeverity(d.severity)
            for (line in layout.getLineForOffset(start)..layout.getLineForOffset(end)) {
                val lineStart = maxOf(start, layout.getLineStart(line))
                val lineEnd = minOf(end, layout.getLineEnd(line))
                if (lineEnd <= lineStart) continue
                val x1 = layout.getHorizontalPosition(lineStart, true)
                val x2 = maxOf(layout.getHorizontalPosition(lineEnd, true), x1 + step * 2)
                val y = layout.getLineBottom(line) - amplitude
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(x1, y)
                    var x = x1
                    var up = true
                    while (x < x2) {
                        x += step
                        lineTo(minOf(x, x2), if (up) y - amplitude else y + amplitude)
                        up = !up
                    }
                }
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.dp.toPx()))
            }
        }
    }
}

@Composable
private fun DiagnosticBar(diagnostic: LspDiagnostic, fontSize: Float, modifier: Modifier = Modifier) {
    val colors = SlayerTheme.colors
    val color = DiagnosticColors.forSeverity(diagnostic.severity)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(colors.surface.copy(alpha = 0.95f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 5.dp).size(8.dp).background(color, RoundedCornerShape(4.dp)))
        Spacer(Modifier.width(8.dp))
        Text(
            // Servers like Ruff separate a "help:" line with a blank one; keep the bar compact.
            text = diagnostic.message.replace(Regex("\n\\s*\n"), "\n").trim() + (diagnostic.source?.let { "  ($it)" } ?: ""),
            color = colors.text,
            fontSize = (fontSize * 0.8f).sp,
            maxLines = 3,
        )
    }
}

/**
 * For canvases that draw over the text: the text field's inset and no size of their own
 * (drawing is not clipped to it). See [coverText] for why they never take the text's size.
 */
private val TextOverlay = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)

private const val MAX_DRAWN_DIAGNOSTICS = 200

/** Characters around the caret scanned for word completions. */
private const val SUGGESTION_SCAN = 100_000

/**
 * With "hide the assistant bar" on, the keyboard gets a visible-password, no-suggestions
 * field, like the terminal: no suggestion strip, yet TalkBack still reads what is typed
 * and no keyboard offers saved passwords (a real password field did both).
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun NoSuggestionsIme(enabled: Boolean, content: @Composable () -> Unit) {
    if (!enabled) { content(); return }
    androidx.compose.ui.platform.InterceptPlatformTextInput(
        interceptor = { request, next ->
            next.startInputMethod(object : androidx.compose.ui.platform.PlatformTextInputMethodRequest {
                override fun createInputConnection(outAttributes: android.view.inputmethod.EditorInfo): android.view.inputmethod.InputConnection {
                    val connection = request.createInputConnection(outAttributes)
                    outAttributes.inputType = android.view.inputmethod.EditorInfo.TYPE_CLASS_TEXT or
                        android.view.inputmethod.EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                        android.view.inputmethod.EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                    return connection
                }
            })
        },
        content = content,
    )
}
