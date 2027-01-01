package com.slayereditor.app.ui.terminal

import android.annotation.SuppressLint
import android.content.ClipboardManager
import android.content.Context
import android.util.Log
import android.view.KeyEvent as AndroidKeyEvent
import android.view.ViewGroup
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ClearAll
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.foundation.Canvas
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.animation.togetherWith
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.material.icons.filled.TipsAndUpdates
import androidx.compose.foundation.basicMarquee
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.draw.alpha
import androidx.core.graphics.toColorInt
import androidx.core.net.toUri
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.SharedFlow
import com.slayereditor.app.engine.TerminalChunk
import com.slayereditor.app.engine.TerminalSnapshot
import kotlinx.coroutines.launch
import com.slayereditor.app.R
import com.slayereditor.app.data.ConsoleItem
import com.slayereditor.app.ui.copyText
import com.slayereditor.app.ui.toolbar.autoSpacing
import com.slayereditor.app.ui.toolbar.collapsedItems
import com.slayereditor.app.ui.theme.actionRed

// Only created from code (never inflated), so the XML constructors are not needed.
@SuppressLint("ViewConstructor")
private class TerminalWebView(
    context: Context,
    private val onKeyInput: (String) -> Unit,
    var hideAssistantBar: Boolean = true,
    var isScreenKeyboardLocked: Boolean = false,
) : WebView(context) {

    var onFocusChange: ((Boolean) -> Unit)? = null

    /** Ctrl + mouse wheel: called with the wheel amount (positive = up), not passed to the page. */
    var onCtrlScroll: ((Float) -> Unit)? = null

    // Caught here, before Chromium, which would turn Ctrl + wheel into a page zoom
    // that the page blocks (user-scalable=no) instead of a wheel event for the JS.
    override fun onGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        if (event.action == android.view.MotionEvent.ACTION_SCROLL &&
            (event.metaState and AndroidKeyEvent.META_CTRL_ON) != 0
        ) {
            val v = event.getAxisValue(android.view.MotionEvent.AXIS_VSCROLL)
            if (v != 0f) onCtrlScroll?.invoke(v)
            return true
        }
        return super.onGenericMotionEvent(event)
    }

    override fun onCheckIsTextEditor(): Boolean = !isScreenKeyboardLocked

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection? {
        if (isScreenKeyboardLocked) return null
        outAttrs.inputType = if (hideAssistantBar) {
            EditorInfo.TYPE_CLASS_TEXT or
                    EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                    EditorInfo.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
        } else {
            EditorInfo.TYPE_CLASS_TEXT or EditorInfo.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        }
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_EXTRACT_UI or
                EditorInfo.IME_FLAG_NO_FULLSCREEN or
                EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or
                EditorInfo.IME_ACTION_NONE
        return TerminalInputConnection(this, true, onKeyInput)
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        if (hasWindowFocus && isScreenKeyboardLocked) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(windowToken, 0)
            imm.restartInput(this)
        }
    }

    override fun onFocusChanged(focused: Boolean, direction: Int, previouslyFocusedRect: android.graphics.Rect?) {
        super.onFocusChanged(focused, direction, previouslyFocusedRect)
        onFocusChange?.invoke(focused)
        if (focused && isScreenKeyboardLocked) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
            imm.hideSoftInputFromWindow(windowToken, 0)
            imm.restartInput(this)
            post {
                imm.hideSoftInputFromWindow(windowToken, 0)
            }
        }
    }
}

private class TerminalInputConnection(
    view: android.view.View,
    fullEditor: Boolean,
    private val onKeyInput: (String) -> Unit,
) : BaseInputConnection(view, fullEditor) {
    private val deadKeys = com.slayereditor.app.ui.editor.DeadKeys()

    // The word an IME is still composing. It reaches the shell when committed, or when
    // the IME finishes composing without a commit (Samsung Keyboard, CJK keyboards do).
    private var composing = ""

    // The word just sent by finishComposingText(): some IMEs then also commit it.
    private var flushed = ""

    override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
        composing = ""
        val s = text?.toString().orEmpty()
        val again = flushed.isNotEmpty() && s == flushed
        flushed = ""
        if (!again && s.isNotEmpty()) onKeyInput(s)
        return true
    }

    override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
        if (beforeLength > 0) {
            repeat(beforeLength) { onKeyInput("") }
        }
        return true
    }

    override fun sendKeyEvent(event: AndroidKeyEvent): Boolean {
        if (event.action == AndroidKeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                AndroidKeyEvent.KEYCODE_ENTER -> { onKeyInput("\r"); return true }
                AndroidKeyEvent.KEYCODE_DEL -> { onKeyInput(""); return true }
                AndroidKeyEvent.KEYCODE_TAB -> { onKeyInput("\t"); return true }
                AndroidKeyEvent.KEYCODE_DPAD_UP -> { onKeyInput("[A"); return true }
                AndroidKeyEvent.KEYCODE_DPAD_DOWN -> { onKeyInput("[B"); return true }
                AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> { onKeyInput("[C"); return true }
                AndroidKeyEvent.KEYCODE_DPAD_LEFT -> { onKeyInput("[D"); return true }
                AndroidKeyEvent.KEYCODE_ESCAPE -> { onKeyInput(""); return true }
                else -> {
                    val c = event.unicodeChar
                    if (c != 0) {
                        deadKeys.feed(c)?.let(onKeyInput)
                        return true
                    }
                }
            }
        }
        return super.sendKeyEvent(event)
    }

    override fun setComposingText(text: CharSequence?, newCursorPosition: Int): Boolean {
        flushed = ""
        composing = text?.toString().orEmpty()
        return true
    }

    override fun finishComposingText(): Boolean {
        val word = composing
        composing = ""
        flushed = word
        if (word.isNotEmpty()) onKeyInput(word)
        return true
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun TerminalPanel(
    events: SharedFlow<TerminalChunk>,
    snapshot: () -> TerminalSnapshot,
    tabs: List<Int>,
    activeTabId: Int,
    onSelectTab: (Int) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    stopEnabled: Boolean,
    terminalFontSize: Float = 13f,
    terminalFontFamily: String = "monospace",
    terminalFontFilePath: String? = null,
    hideAssistantBar: Boolean = true,
    cursorBlinkMode: com.slayereditor.app.data.CursorBlinkMode = com.slayereditor.app.data.CursorBlinkMode.FOCUSED,
    isScreenKeyboardLocked: Boolean = false,
    isDraggingDock: Boolean = false,
    onDockDragStart: () -> Unit = {},
    onDockDrag: (Offset) -> Unit = {},
    onDockDragEnd: () -> Unit = {},
    onStopClick: () -> Unit,
    onClearClick: () -> Unit,
    onTerminalInput: (Int, String) -> Unit,
    onResize: ((Int, Int, Int) -> Unit)? = null,
    onTerminalFontSizeChange: (Float) -> Unit = {},
    /** The page's process died: this panel's WebView is dead and a new panel must replace it. */
    onRendererGone: () -> Unit = {},
    buttonScale: Float = 1f,
    consoleSpacing: Float = 1f,
    consoleSpacerMin: Float = 0f,
    installing: Boolean = false,
    installStatus: String? = null,
    consoleSpacingAuto: Boolean = true,
    onConsoleEffectiveSpacing: (Float) -> Unit = {},
    consoleOrder: List<ConsoleItem> = ConsoleItem.DEFAULT,
    consoleOverflow: Set<ConsoleItem> = ConsoleItem.DEFAULT_OVERFLOW,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
    var webViewRef by remember { mutableStateOf<TerminalWebView?>(null) }
    var isWebViewReady by remember { mutableStateOf(false) }
    // Live chunks that arrive before the page has replayed the history snapshot.
    val pendingOutput = remember { ArrayDeque<TerminalChunk>() }
    // Ctrl + mouse wheel zoom, starting from the size in use.
    val wheelZoom = remember { com.slayereditor.app.ui.editor.WheelZoom() }
    SideEffect { wheelZoom.sync(terminalFontSize) }
    var replayedSeq by remember { mutableLongStateOf(-1L) }
    val scope = rememberCoroutineScope()
    val currentActiveTab by rememberUpdatedState(activeTabId)
    val currentTabs by rememberUpdatedState(tabs)
    // Keys, header buttons and the IME always type into the tab being shown.
    val sendInput: (String) -> Unit = { text -> onTerminalInput(currentActiveTab, text) }
    val deadKeys = remember { com.slayereditor.app.ui.editor.DeadKeys() }

    // Runs once the page is ready: create a terminal per tab, redraw each one's
    // history, then apply the live chunks newer than that snapshot.
    fun replayHistory(wv: WebView) {
        if (replayedSeq >= 0) return
        val snap = snapshot()
        wv.evaluateJavascript("syncTabs([${currentTabs.joinToString(",")}], $currentActiveTab)", null)
        snap.histories.forEach { (id, text) -> if (text.isNotEmpty()) writeToXterm(wv, id, text) }
        while (pendingOutput.isNotEmpty()) {
            val chunk = pendingOutput.removeFirst()
            if (chunk.seq > snap.seq) writeToXterm(wv, chunk.sessionId, chunk.text)
        }
        replayedSeq = snap.seq
        isWebViewReady = true
    }
    val pastedMsg = stringResource(R.string.pasted_toast)
    val copiedMsg = stringResource(R.string.copied_toast)
    val copyFailedMsg = stringResource(R.string.copy_too_large)
    val allCopiedMsg = stringResource(R.string.all_content_copied_toast)

    fun colorToHex(c: Color): String {
        val r = (c.red * 255).toInt()
        val g = (c.green * 255).toInt()
        val b = (c.blue * 255).toInt()
        return "#%02x%02x%02x".format(r, g, b)
    }

    val termBg = colors.terminalBackground
    val termFg = colors.text
    val termCursor = colors.primary
    val termSelBg = "rgba(${(colors.primary.red * 255).toInt()},${(colors.primary.green * 255).toInt()},${(colors.primary.blue * 255).toInt()},0.3)"

    val useForced = cursorBlinkMode == com.slayereditor.app.data.CursorBlinkMode.BOTH ||
            cursorBlinkMode == com.slayereditor.app.data.CursorBlinkMode.TERMINAL_ONLY
    val useNative = cursorBlinkMode == com.slayereditor.app.data.CursorBlinkMode.FOCUSED
    val hideCursor = cursorBlinkMode == com.slayereditor.app.data.CursorBlinkMode.EDITOR_ONLY ||
            cursorBlinkMode == com.slayereditor.app.data.CursorBlinkMode.NONE

    LaunchedEffect(isWebViewReady, cursorBlinkMode) {
        if (isWebViewReady) {
            val wv = webViewRef ?: return@LaunchedEffect
            val jsMode = when {
                useForced -> "forced"
                useNative -> "native"
                else -> "none"
            }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                wv.evaluateJavascript("setBlinkMode('$jsMode')", null)
            }
        }
    }

    // The terminal panel's focus, whichever way it is held: the WebView itself
    // (screen keyboard enabled) or the panel's Compose focus target (locked).
    val panelFocusRequester = remember { FocusRequester() }
    var panelFocused by remember { mutableStateOf(false) }
    var webViewFocused by remember { mutableStateOf(false) }
    val terminalFocused = panelFocused || webViewFocused

    LaunchedEffect(terminalFocused, isWebViewReady) {
        if (isWebViewReady) webViewRef?.evaluateJavascript("setFocused($terminalFocused)", null)
    }

    // The page's side of the lock, once per change: no editable element, no text selection.
    LaunchedEffect(isScreenKeyboardLocked, isWebViewReady) {
        if (isWebViewReady) {
            val select = if (isScreenKeyboardLocked) "none" else ""
            webViewRef?.evaluateJavascript(
                "setInputLocked($isScreenKeyboardLocked);" +
                    "document.body.style.webkitUserSelect='$select';document.body.style.userSelect='$select'",
                null,
            )
        }
    }

    LaunchedEffect(terminalFontSize, isWebViewReady) {
        if (isWebViewReady) {
            val wv = webViewRef ?: return@LaunchedEffect
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                wv.evaluateJavascript("setFontSize(${terminalFontSize.toInt()})", null)
            }
        }
    }

    LaunchedEffect(terminalFontFamily, terminalFontFilePath, isWebViewReady) {
        if (isWebViewReady) {
            val wv = webViewRef ?: return@LaunchedEffect
            // As JavaScript string literals: a font file name is data, whatever it holds.
            val family = org.json.JSONObject.quote(terminalFontFamily)
            if (terminalFontFilePath != null) {
                val dataUri = kotlinx.coroutines.withContext(Dispatchers.IO) {
                    try {
                        val bytes = java.io.File(terminalFontFilePath).readBytes()
                        val b64 = android.util.Base64.encodeToString(bytes, android.util.Base64.NO_WRAP)
                        val ext = terminalFontFilePath.substringAfterLast('.').lowercase()
                        val mime = if (ext == "otf") "font/opentype" else "font/truetype"
                        "data:$mime;base64,$b64"
                    } catch (_: Exception) { null }
                }
                if (dataUri != null) {
                    kotlinx.coroutines.withContext(Dispatchers.Main) {
                        wv.evaluateJavascript("registerFont($family, ${org.json.JSONObject.quote(dataUri)})", null)
                    }
                }
            }
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                wv.evaluateJavascript("setFontFamily(${org.json.JSONObject.quote("\"$terminalFontFamily\", monospace")})", null)
            }
        }
    }

    LaunchedEffect(termBg, termFg, termCursor, colors, isWebViewReady) {
        if (isWebViewReady) {
            val wv = webViewRef ?: return@LaunchedEffect
            kotlinx.coroutines.withContext(Dispatchers.Main) {
                val bg = colorToHex(termBg)
                val fg = colorToHex(termFg)
                val cur = colorToHex(termCursor)
                val ansiArray = listOf(
                    colors.ansiBlack, colors.ansiRed, colors.ansiGreen, colors.ansiYellow,
                    colors.ansiBlue, colors.ansiMagenta, colors.ansiCyan, colors.ansiWhite,
                    colors.ansiBrightBlack, colors.ansiBrightRed, colors.ansiBrightGreen, colors.ansiBrightYellow,
                    colors.ansiBrightBlue, colors.ansiBrightMagenta, colors.ansiBrightCyan, colors.ansiBrightWhite,
                ).joinToString(",") { "'${colorToHex(it)}'" }
                wv.evaluateJavascript("setTheme('$bg','$fg','$cur','$termSelBg',[$ansiArray])", null)
                wv.setBackgroundColor(bg.toColorInt())
            }
        }
    }

    // Subscribed from the first composition, so nothing emitted while the page
    // loads is missed; chunks already in the snapshot are skipped by seq.
    LaunchedEffect(events) {
        // A flooding program (e.g. `while True: print(1)`) emits thousands of
        // tiny chunks. Writing each one with its own evaluateJavascript call
        // swamps the main thread, so output — and the KeyboardInterrupt after a
        // Stop — lags for seconds. Instead we coalesce whatever arrived since the
        // last frame into one write per session, draining the backlog fast.
        val buffers = LinkedHashMap<Int, StringBuilder>()
        val lock = Any()
        // Signalled when output is buffered; between signals nothing runs (it used to poll
        // every 16 ms forever, in the background too).
        val dirty = kotlinx.coroutines.channels.Channel<Unit>(kotlinx.coroutines.channels.Channel.CONFLATED)
        val flusher = launch(Dispatchers.Main) {
            for (signal in dirty) {
                val batch: List<Pair<Int, String>> = synchronized(lock) {
                    if (buffers.isEmpty()) emptyList()
                    else buffers.map { it.key to it.value.toString() }.also { buffers.clear() }
                }
                val wv = webViewRef
                if (batch.isNotEmpty() && isWebViewReady && wv != null) {
                    batch.forEach { (sid, text) -> writeToXterm(wv, sid, text) }
                }
                delay(FLUSH_FRAME_MS) // what arrives meanwhile goes in the next single write
            }
        }
        try {
            events.collect { chunk ->
                if (isWebViewReady && webViewRef != null) {
                    if (chunk.seq > replayedSeq) {
                        synchronized(lock) {
                            buffers.getOrPut(chunk.sessionId) { StringBuilder() }.append(chunk.text)
                        }
                        dirty.trySend(Unit)
                    }
                } else {
                    // Before the page is up: the history snapshot taken then holds all of it,
                    // so only the newest chunks matter (a page that never loads, an old WebView).
                    pendingOutput.addLast(chunk)
                    if (pendingOutput.size > MAX_PENDING_CHUNKS) pendingOutput.removeFirst()
                }
            }
        } finally {
            flusher.cancel()
        }
    }

    LaunchedEffect(tabs, activeTabId, isWebViewReady) {
        if (isWebViewReady) {
            webViewRef?.evaluateJavascript("syncTabs([${tabs.joinToString(",")}], $activeTabId)", null)
        }
    }

    LaunchedEffect(isScreenKeyboardLocked) {
        if (isScreenKeyboardLocked) {
            val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
            val activity = context as? android.app.Activity
            activity?.window?.let { w ->
                w.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
                androidx.core.view.WindowCompat.getInsetsController(w, w.decorView).hide(
                    androidx.core.view.WindowInsetsCompat.Type.ime()
                )
            }
            webViewRef?.let { wv ->
                imm.hideSoftInputFromWindow(wv.windowToken, 0)
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.terminalBackground)
            // With the screen keyboard locked the WebView is not focusable (so no IME
            // or keyboard toolbar can open); the panel itself takes focus and turns
            // physical key presses into terminal input.
            .focusRequester(panelFocusRequester)
            .onFocusChanged { panelFocused = it.hasFocus && isScreenKeyboardLocked }
            .focusable(enabled = isScreenKeyboardLocked)
            .onPreviewKeyEvent { keyEvent ->
                if (isScreenKeyboardLocked && keyEvent.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) {
                    val nativeEvent = keyEvent.nativeKeyEvent as? android.view.KeyEvent
                    val special = nativeEvent?.let { terminalSequenceFor(it) }
                    if (special != null) {
                        sendInput(special)
                        true
                    } else if (nativeEvent != null) {
                        when (nativeEvent.keyCode) {
                            android.view.KeyEvent.KEYCODE_ENTER -> { sendInput("\r"); true }
                            android.view.KeyEvent.KEYCODE_DEL -> { sendInput(""); true }
                            android.view.KeyEvent.KEYCODE_TAB -> { sendInput("\t"); true }
                            android.view.KeyEvent.KEYCODE_DPAD_UP -> { sendInput("[A"); true }
                            android.view.KeyEvent.KEYCODE_DPAD_DOWN -> { sendInput("[B"); true }
                            android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { sendInput("[C"); true }
                            android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { sendInput("[D"); true }
                            android.view.KeyEvent.KEYCODE_ESCAPE -> { sendInput(""); true }
                            else -> {
                                val c = nativeEvent.unicodeChar
                                if (c != 0) {
                                    // A dead key (´ ~ ^) waits to be composed with the next letter.
                                    deadKeys.feed(c)?.let(sendInput)
                                    true
                                } else false
                            }
                        }
                    } else false
                } else false
            }
    ) {
        TerminalHeader(
            tabs = tabs,
            activeTabId = activeTabId,
            onSelectTab = onSelectTab,
            onNewTab = onNewTab,
            onCloseTab = onCloseTab,
            stopEnabled = stopEnabled,
            isDragging = isDraggingDock,
            buttonScale = buttonScale,
            spacing = consoleSpacing,
            spacerMin = consoleSpacerMin,
            spacingAuto = consoleSpacingAuto,
            onEffectiveSpacing = onConsoleEffectiveSpacing,
            order = consoleOrder,
            overflow = consoleOverflow,
            onDragStart = onDockDragStart,
            onDrag = onDockDrag,
            onDragEnd = onDockDragEnd,
            onStopClick = onStopClick,
            onClearClick = {
                webViewRef?.evaluateJavascript("clearTerminal()", null)
                onClearClick()
            },
            onUpClick = { sendInput("[A") },
            onDownClick = { sendInput("[B") },
            onLeftClick = { sendInput("[D") },
            onRightClick = { sendInput("[C") },
            onEscClick = { sendInput("") },
            onTabClick = { sendInput("	") },
            onPasteClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                val clip = clipboard.primaryClip?.getItemAt(0)?.text?.toString()
                if (!clip.isNullOrEmpty()) {
                    // Through xterm.js: with bracketed paste (bash enables it) the shell shows
                    // a multi-line clipboard instead of running each line as it arrives.
                    webViewRef?.evaluateJavascript("pasteText(${org.json.JSONObject.quote(clip)})", null)
                    Toast.makeText(context, pastedMsg, Toast.LENGTH_SHORT).show()
                }
            },
            onCopyClick = {
                webViewRef?.evaluateJavascript("getSelection()") { result ->
                    val text = decodeJsString(result)
                    if (text.isNotEmpty()) {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val ok = clipboard.copyText("terminal", text)
                        Toast.makeText(context, if (ok) copiedMsg else copyFailedMsg, Toast.LENGTH_SHORT).show()
                    } else {
                        webViewRef?.evaluateJavascript("selectAll()") { _ ->
                            webViewRef?.evaluateJavascript("getSelection()") { allResult ->
                                val allText = decodeJsString(allResult)
                                if (allText.isNotEmpty()) {
                                    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    val ok = clipboard.copyText("terminal", allText)
                                    Toast.makeText(context, if (ok) allCopiedMsg else copyFailedMsg, Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                }
            }
        )

        AndroidView(
            factory = { context ->
                TerminalWebView(context, onKeyInput = { input ->
                    scope.launch(Dispatchers.Main) {
                        sendInput(input)
                    }
                }, hideAssistantBar = hideAssistantBar, isScreenKeyboardLocked = isScreenKeyboardLocked).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    isFocusable = true
                    isFocusableInTouchMode = true
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Only file:///android_asset is loaded, which works without file access.
                    settings.allowFileAccess = false

                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        // The page exposes TerminalBridge (it types into the shell), so the
                        // WebView must never navigate to anything but the bundled page.
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: android.webkit.WebResourceRequest?,
                        ): Boolean = true

                        override fun onPageFinished(view: WebView?, url: String?) {
                            super.onPageFinished(view, url)
                            view?.let { replayHistory(it) }
                        }

                        // Android kills the page's process when memory is short (a compiler
                        // with many tabs open), and an app that does not answer here is
                        // killed with it: unsaved work and running programs gone. The shells
                        // and their history live in the app, so only the page is made again.
                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: android.webkit.RenderProcessGoneDetail?,
                        ): Boolean {
                            isWebViewReady = false
                            onRendererGone()
                            return true
                        }
                    }

                    addJavascriptInterface(object {
                        @JavascriptInterface
                        fun onInput(sessionId: Int, data: String) {
                            scope.launch(Dispatchers.Main) {
                                onTerminalInput(sessionId, data)
                            }
                        }

                        @JavascriptInterface
                        fun onResize(sessionId: Int, cols: Int, rows: Int) {
                            scope.launch(Dispatchers.Main) {
                                onResize?.invoke(sessionId, cols, rows)
                            }
                        }

                        /** A link clicked in the terminal: opened in the browser (http/https only). */
                        @JavascriptInterface
                        fun openLink(url: String) {
                            val uri = url.toUri()
                            if (uri.scheme != "http" && uri.scheme != "https") return
                            scope.launch(Dispatchers.Main) {
                                try {
                                    context.startActivity(
                                        android.content.Intent(android.content.Intent.ACTION_VIEW, uri)
                                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                                    )
                                } catch (_: android.content.ActivityNotFoundException) {
                                }
                            }
                        }

                        /** Pinch zoom in the terminal: the size the page already applied. */
                        @JavascriptInterface
                        fun onFontSize(size: Int) {
                            scope.launch(Dispatchers.Main) {
                                onTerminalFontSizeChange(size.toFloat().coerceIn(8f, 32f))
                            }
                        }

                        /** Text selected by a long press and drag: copied when the finger lifts. */
                        @JavascriptInterface
                        fun copySelection(text: String) {
                            if (text.isEmpty()) return
                            scope.launch(Dispatchers.Main) {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                val ok = clipboard.copyText("terminal", text)
                                Toast.makeText(context, if (ok) copiedMsg else copyFailedMsg, Toast.LENGTH_SHORT).show()
                            }
                        }

                        /** Feedback when a long press starts a selection. */
                        @JavascriptInterface
                        fun haptic() {
                            scope.launch(Dispatchers.Main) {
                                webViewRef?.performHapticFeedback(
                                    android.view.HapticFeedbackConstants.LONG_PRESS,
                                    android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
                                )
                            }
                        }

                        @JavascriptInterface
                        fun onReady() {
                            scope.launch(Dispatchers.Main) {
                                webViewRef?.let { replayHistory(it) }
                            }
                        }
                    }, "TerminalBridge")

                    setBackgroundColor(colorToHex(termBg).toColorInt())

                    // Returns false: the WebView still gets the event and performs its own
                    // click handling, so performClick() is not skipped.
                    @SuppressLint("ClickableViewAccessibility")
                    setOnTouchListener { v, event ->
                        val twv = v as TerminalWebView
                        // Let the WebView (and xterm's own touch panning in JS) handle the
                        // gesture so drag-to-scroll works; don't force the keyboard on every
                        // touch. On touch-down, ask parents not to steal the gesture.
                        if (event.action == android.view.MotionEvent.ACTION_DOWN) {
                            v.parent?.requestDisallowInterceptTouchEvent(true)
                        }
                        if (twv.isScreenKeyboardLocked && event.action == android.view.MotionEvent.ACTION_UP) {
                            panelFocusRequester.requestFocus()
                        }
                        false
                    }

                    // A held finger over text would start the WebView's native text
                    // selection, which freezes the drag-to-scroll in JS. Consume it.
                    setOnLongClickListener { true }
                    isHapticFeedbackEnabled = false

                    onFocusChange = { focused -> webViewFocused = focused }
                    onCtrlScroll = { amount ->
                        // One point per wheel notch; a trackpad's fractions add up.
                        wheelZoom.add(amount)?.let { size -> onTerminalFontSizeChange(size) }
                    }
                    loadUrl("file:///android_asset/terminal.html")
                    webViewRef = this
                }
            },
            update = { webView ->
                (webView as TerminalWebView).apply {
                    // Runs on every recomposition (each line of an install's status): only the
                    // cheap view properties here. Locking drops the focus and restarts the
                    // input once, when it changes (or if the view somehow got the focus back);
                    // the page's side is in the effect on the lock above.
                    val lockChanged = this.isScreenKeyboardLocked != isScreenKeyboardLocked
                    this.hideAssistantBar = hideAssistantBar
                    this.isScreenKeyboardLocked = isScreenKeyboardLocked
                    isFocusable = !isScreenKeyboardLocked
                    isFocusableInTouchMode = !isScreenKeyboardLocked
                    isLongClickable = !isScreenKeyboardLocked
                    if (isScreenKeyboardLocked && (lockChanged || hasFocus())) {
                        if (hasFocus()) {
                            clearFocus()
                            panelFocusRequester.requestFocus()
                        }
                        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
                        imm.hideSoftInputFromWindow(windowToken, 0)
                        imm.restartInput(this)
                    }
                }
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .testTag("terminal"), // the emulator tests tap it
        )

        // At the foot of the console: clear of the keyboard-language bubble some
        // devices float mid-screen, and where the eye already follows the output.
        if (installing) InstallTicker(installStatus)
    }

    // In the background the page stops blinking the cursor and the WebView pauses its
    // rendering; output still arrives and is drawn when the app comes back.
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            val wv = webViewRef ?: return@LifecycleEventObserver
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    if (isWebViewReady) wv.evaluateJavascript("setAppVisible(false)", null)
                    wv.onPause()
                }
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    wv.onResume()
                    if (isWebViewReady) wv.evaluateJavascript("setAppVisible(true)", null)
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(Unit) {
        onDispose {
            webViewRef?.destroy()
            webViewRef = null
        }
    }
}

/**
 * Terminal byte sequences for keys a physical keyboard sends that are not plain
 * characters (Ctrl+letter, Alt+key, navigation/editing keys). Null for the rest.
 */
internal fun terminalSequenceFor(e: android.view.KeyEvent): String? =
    terminalSequence(e.keyCode, e.isCtrlPressed, e.isAltPressed, e.isShiftPressed, e.getUnicodeChar(0),
        e.getUnicodeChar(e.metaState and android.view.KeyEvent.META_ALT_MASK.inv()))

/**
 * The bytes a key of a physical keyboard sends to the shell (xterm conventions), or null
 * for a plain character. [plainChar] is the key's char without modifiers, [altChar] without Alt.
 */
internal fun terminalSequence(code: Int, ctrl: Boolean, alt: Boolean, shift: Boolean, plainChar: Int, altChar: Int): String? {
    val esc = "\u001B"
    // Ctrl / Shift / Alt on arrows and Home/End: xterm's modifier codes (1;5 = Ctrl...).
    val mod = 1 + (if (shift) 1 else 0) + (if (alt) 2 else 0) + (if (ctrl) 4 else 0)
    val arrow = when (code) {
        android.view.KeyEvent.KEYCODE_DPAD_UP -> 'A'
        android.view.KeyEvent.KEYCODE_DPAD_DOWN -> 'B'
        android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> 'C'
        android.view.KeyEvent.KEYCODE_DPAD_LEFT -> 'D'
        android.view.KeyEvent.KEYCODE_MOVE_HOME -> 'H'
        android.view.KeyEvent.KEYCODE_MOVE_END -> 'F'
        else -> null
    }
    if (arrow != null && mod > 1) return "$esc[1;$mod$arrow"
    if (code == android.view.KeyEvent.KEYCODE_TAB && shift) return "$esc[Z"
    functionKey(code)?.let { return it }
    if (ctrl && !alt) {
        return when {
            plainChar in 'a'.code..'z'.code -> (plainChar - 'a'.code + 1).toChar().toString()
            plainChar in 'A'.code..'Z'.code -> (plainChar - 'A'.code + 1).toChar().toString()
            plainChar == '['.code -> esc
            plainChar == '\\'.code -> "\u001C"
            plainChar == ']'.code -> "\u001D"
            plainChar == '^'.code -> "\u001E"
            plainChar == '_'.code || plainChar == '-'.code -> "\u001F"
            plainChar == '?'.code -> "\u007F"
            plainChar == ' '.code || plainChar == '@'.code -> "\u0000"
            else -> null
        }
    }
    val seq = when (code) {
        android.view.KeyEvent.KEYCODE_FORWARD_DEL -> "$esc[3~"
        android.view.KeyEvent.KEYCODE_MOVE_HOME -> "$esc[H"
        android.view.KeyEvent.KEYCODE_MOVE_END -> "$esc[F"
        android.view.KeyEvent.KEYCODE_PAGE_UP -> "$esc[5~"
        android.view.KeyEvent.KEYCODE_PAGE_DOWN -> "$esc[6~"
        android.view.KeyEvent.KEYCODE_INSERT -> "$esc[2~"
        else -> null
    }
    if (seq != null) return seq
    // Alt+Backspace erases a word, like in desktop terminals.
    if (alt && code == android.view.KeyEvent.KEYCODE_DEL) return esc + "\u007F"
    if (alt && altChar != 0) return esc + altChar.toChar()
    return null
}

/** xterm's sequences for F1-F12. */
private fun functionKey(code: Int): String? {
    val esc = "\u001B"
    return when (code) {
        android.view.KeyEvent.KEYCODE_F1 -> "${esc}OP"
        android.view.KeyEvent.KEYCODE_F2 -> "${esc}OQ"
        android.view.KeyEvent.KEYCODE_F3 -> "${esc}OR"
        android.view.KeyEvent.KEYCODE_F4 -> "${esc}OS"
        android.view.KeyEvent.KEYCODE_F5 -> "$esc[15~"
        android.view.KeyEvent.KEYCODE_F6 -> "$esc[17~"
        android.view.KeyEvent.KEYCODE_F7 -> "$esc[18~"
        android.view.KeyEvent.KEYCODE_F8 -> "$esc[19~"
        android.view.KeyEvent.KEYCODE_F9 -> "$esc[20~"
        android.view.KeyEvent.KEYCODE_F10 -> "$esc[21~"
        android.view.KeyEvent.KEYCODE_F11 -> "$esc[23~"
        android.view.KeyEvent.KEYCODE_F12 -> "$esc[24~"
        else -> null
    }
}

private fun writeToXterm(webView: WebView, sessionId: Int, data: String) {
    // Large histories go in pieces to keep each evaluateJavascript call small.
    if (data.length > XTERM_WRITE_PIECE) {
        // Never between the two halves of a surrogate pair (an emoji would break).
        var start = 0
        while (start < data.length) {
            var end = minOf(start + XTERM_WRITE_PIECE, data.length)
            if (end < data.length && Character.isHighSurrogate(data[end - 1])) end--
            writeToXterm(webView, sessionId, data.substring(start, end))
            start = end
        }
        return
    }
    val escaped = buildString(data.length + 16) {
        for (c in data) {
            when (c) {
                '\\' -> append("\\\\")
                '\'' -> append("\\'")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '' -> append("\\x1b")
                '' -> append("\\x07")
                '' -> append("\\b")
                // Line terminators in older JavaScript: inside a '...' literal they end
                // the script with a syntax error (old WebViews), dropping the output.
                '\u2028' -> append("\\u2028")
                '\u2029' -> append("\\u2029")
                else -> if (c.code < 32) append("\\x${c.code.toString(16).padStart(2, '0')}") else append(c)
            }
        }
    }
    webView.evaluateJavascript("writeOutput($sessionId, '$escaped')", null)
}

private const val XTERM_WRITE_PIECE = 32 * 1024
// Output that arrives within one frame goes to the page in one write.
private const val FLUSH_FRAME_MS = 16L
private const val MAX_PENDING_CHUNKS = 2_000

/**
 * The string an evaluateJavascript callback returns, which arrives JSON-encoded
 * (quoted, with \" \\ \t \uXXXX escapes); "" for null or a non-string result.
 */
private fun decodeJsString(result: String?): String =
    if (result.isNullOrEmpty() || result == "null") ""
    else try { org.json.JSONArray("[$result]").optString(0, "") } catch (_: Exception) { "" }

@Composable
private fun TerminalHeader(
    tabs: List<Int>,
    activeTabId: Int,
    onSelectTab: (Int) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    stopEnabled: Boolean,
    isDragging: Boolean,
    buttonScale: Float = 1f,
    spacing: Float = 1f,
    spacerMin: Float = 0f,
    spacingAuto: Boolean = true,
    onEffectiveSpacing: (Float) -> Unit = {},
    order: List<ConsoleItem> = ConsoleItem.DEFAULT,
    overflow: Set<ConsoleItem> = ConsoleItem.DEFAULT_OVERFLOW,
    onDragStart: () -> Unit,
    onDrag: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onStopClick: () -> Unit,
    onClearClick: () -> Unit,
    onCopyClick: () -> Unit,
    onUpClick: () -> Unit,
    onDownClick: () -> Unit,
    onLeftClick: () -> Unit,
    onRightClick: () -> Unit,
    onEscClick: () -> Unit,
    onTabClick: () -> Unit,
    onPasteClick: () -> Unit,
) {
    val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
    val btnSize = (44 * buttonScale).dp
    val iconSz = (20 * buttonScale).dp
    val dragIconSz = (20 * buttonScale).dp
    // D-pad dimensions — arrow buttons same width as others, 2/3 height
    val arrowH = (btnSize.value / 1.5f).dp
    val arrowGap = (6 * buttonScale).dp   // gap between center dot and each button
    val dotRadius = (3 * buttonScale).dp   // small center circle
    val dotDiameter = dotRadius * 2
    // Toolbar tall enough for the D-pad: up + gap + dot + gap + down + padding
    val dpadHeight = arrowH * 2 + arrowGap * 2 + dotDiameter
    val headerHeight = maxOf((44 * buttonScale).dp, dpadHeight + (8 * buttonScale).dp)

    var headerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var showTabMenu by remember { mutableStateOf(false) }
    Column {
    Surface(
        color = colors.surface,
        modifier = Modifier
            .fillMaxWidth()
            .height(headerHeight)
            .onGloballyPositioned { headerCoords = it }
            .pointerInput(Unit) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { onDragStart() },
                    onDrag = { change, _ ->
                        change.consume()
                        // Report the finger's ABSOLUTE position in the window, so the
                        // drop zones ("magnetic" edges) can be matched by location.
                        val coords = headerCoords
                        val abs = if (coords != null) coords.localToWindow(change.position) else change.position
                        onDrag(abs)
                    },
                    onDragEnd = { onDragEnd() },
                    onDragCancel = { onDragEnd() }
                )
            }
    ) {
        // Build ordered list of right-side action buttons
        data class TAction(val item: ConsoleItem, val icon: ImageVector?, val label: String, val tint: Color, val onClick: () -> Unit, val text: String? = null, val enabled: Boolean = true)
        val escLabel = stringResource(R.string.escape)
        val tabLabel = stringResource(R.string.key_tab)
        val pasteLabel = stringResource(R.string.paste)
        val copyLabel = stringResource(R.string.copy)
        val stopLabel = stringResource(R.string.stop)
        val stopRed = remember(colors) { colors.actionRed() }
        val clearLabel = stringResource(R.string.clear_terminal)
        val moreLabel = stringResource(R.string.terminal_menu)
        // Buttons in the order configured in Settings; Stop only while running.
        val actions = order.mapNotNull { item ->
            when (item) {
                ConsoleItem.ESC -> TAction(item, null, escLabel, colors.textSecondary, onEscClick, text = "Esc")
                ConsoleItem.TAB -> TAction(item, null, tabLabel, colors.textSecondary, onTabClick, text = "Tab")
                // Always on the bar so the layout never shifts; greyed out when unusable.
                ConsoleItem.STOP -> TAction(item, Icons.Default.Stop, stopLabel, stopRed, onStopClick, enabled = stopEnabled)
                ConsoleItem.CLEAR -> TAction(item, Icons.Default.ClearAll, clearLabel, colors.textSecondary, onClearClick)
                ConsoleItem.PASTE -> TAction(item, Icons.Default.ContentPaste, pasteLabel, colors.textSecondary, onPasteClick)
                ConsoleItem.COPY -> TAction(item, Icons.Default.ContentCopy, copyLabel, colors.textSecondary, onCopyClick)
            }
        }

        var overflowOpen by remember { mutableStateOf(false) }

        val hPad = 2.dp
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val avail = (maxWidth - hPad * 2).value
            // Automatic spacing: the widest spacing (90–100%) that fits every button.
            // Sized for all configured buttons, Stop included, so the spacing does
            // not jump when a program starts or ends.
            val n = order.size
            val effSpacing = if (spacingAuto) {
                autoSpacing(
                    avail,
                    fixed = btnSize.value + spacerMin + (arrowGap * 2 + dotDiameter).value,
                    perUnit = 44 * buttonScale * (2 + n) + 2 * buttonScale * n,
                )
            } else spacing
            LaunchedEffect(effSpacing) { onEffectiveSpacing(effSpacing) }
            val btnW = (44 * buttonScale * effSpacing).dp
            val gap = (2 * buttonScale * effSpacing).dp
            // D-pad width: left + gap + dot + gap + right
            val dpadWidth = btnW * 2 + arrowGap * 2 + dotDiameter
            val bw = btnW.value
            val g = gap.value
            // Left group: menu button only.
            val leftNeeded = btnSize.value
            // Right group: D-pad + action buttons + gaps between them.
            val rightNeeded = dpadWidth.value + actions.size * bw +
                actions.size * g // gaps: dpad-to-first + between actions
            // The spacer between the groups stretches, but never below spacerMin (Settings).
            val sp = spacerMin
            val allFit = (leftNeeded + sp + rightNeeded) <= avail

            // When not all fit, how many action buttons beside D-pad + ⋮?
            val fixedRight = dpadWidth.value + g + bw // dpad + gap + ⋮
            val rightAvail = avail - leftNeeded - sp - fixedRight
            val slotsForActions = if (allFit) actions.size
                else if (rightAvail > 0) ((rightAvail + g) / (bw + g)).toInt() else 0
            // Collapse the items marked "collapse first" (in their order), then the
            // remaining ones from the end; visible buttons keep the configured order.
            val collapsed = collapsedItems(actions.map { it.item }, overflow, slotsForActions)
            val visible = actions.filter { it.item !in collapsed }
            val overflowItems = actions.filter { it.item in collapsed }

            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = hPad), verticalAlignment = Alignment.CenterVertically) {
                // Menu button (left group)
                Box(
                    modifier = Modifier
                        .size(btnSize)
                        .clip(RoundedCornerShape(9.dp))
                        .background(
                            if (isDragging) colors.primary.copy(alpha = 0.20f)
                            else colors.primary.copy(alpha = 0.06f)
                        )
                        .semantics(mergeDescendants = true) { role = Role.Button; onClick { showTabMenu = true; true } }
                        .pointerInput(Unit) { detectTapGestures(onTap = { showTabMenu = true }) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.DragHandle,
                        stringResource(R.string.terminal_menu),
                        tint = if (isDragging) colors.primary else colors.textSecondary,
                        modifier = Modifier.size(dragIconSz)
                    )
                    TerminalTabMenu(
                        expanded = showTabMenu,
                        onDismiss = { showTabMenu = false },
                        tabs = tabs,
                        activeTabId = activeTabId,
                        onSelectTab = onSelectTab,
                        onNewTab = onNewTab,
                        onCloseTab = onCloseTab,
                    )
                }

                Spacer(Modifier.weight(1f).widthIn(min = spacerMin.dp))

                // Right group: D-pad + action buttons, equally spaced
                Row(
                    horizontalArrangement = Arrangement.spacedBy(gap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // D-pad cross — all buttons equidistant from center dot
                    Box(modifier = Modifier.size(width = dpadWidth, height = dpadHeight)) {
                        Canvas(modifier = Modifier.size(dotDiameter).align(Alignment.Center)) {
                            drawCircle(color = colors.textSecondary.copy(alpha = 0.3f), radius = size.minDimension / 2f)
                        }
                        Box(modifier = Modifier.align(Alignment.TopCenter)) {
                            TerminalBtn(Icons.Default.KeyboardArrowUp, stringResource(R.string.up), colors.textSecondary, onUpClick, arrowH, btnW, iconSz)
                        }
                        Box(modifier = Modifier.align(Alignment.BottomCenter)) {
                            TerminalBtn(Icons.Default.KeyboardArrowDown, stringResource(R.string.down), colors.textSecondary, onDownClick, arrowH, btnW, iconSz)
                        }
                        Box(modifier = Modifier.align(Alignment.CenterStart)) {
                            TerminalBtn(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.left), colors.textSecondary, onLeftClick, arrowH, btnW, iconSz)
                        }
                        Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                            TerminalBtn(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.right), colors.textSecondary, onRightClick, arrowH, btnW, iconSz)
                        }
                    }
                    // Action buttons
                    visible.forEach { a ->
                        TerminalBtn(a.icon, a.label, a.tint, a.onClick, btnSize, btnW, iconSz, text = a.text, enabled = a.enabled)
                    }
                    if (overflowItems.isNotEmpty()) {
                        Box {
                            TerminalBtn(Icons.Default.MoreVert, moreLabel, colors.textSecondary, { overflowOpen = true }, btnSize, btnW, iconSz)
                            MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surface, surfaceContainer = colors.surface)) {
                                DropdownMenu(
                                    expanded = overflowOpen,
                                    onDismissRequest = { overflowOpen = false },
                                ) {
                                    overflowItems.forEach { a ->
                                        DropdownMenuItem(
                                            text = { Text(a.text ?: a.label, color = colors.text) },
                                            leadingIcon = {
                                                if (a.icon != null) Icon(a.icon, null, tint = a.tint)
                                                else Text(a.text ?: "", color = a.tint, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            },
                                            enabled = a.enabled,
                                            onClick = { overflowOpen = false; a.onClick() },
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
    // The header row is already full, so tabs get their own slim strip — shown
    // only once there is more than one terminal, keeping the single-tab layout.
    if (tabs.size > 1) {
        TerminalTabStrip(
            tabs = tabs,
            activeTabId = activeTabId,
            onSelectTab = onSelectTab,
            onNewTab = onNewTab,
            onCloseTab = onCloseTab,
            buttonScale = buttonScale,
        )
    }
    }
}

@Composable
private fun TerminalTabMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    tabs: List<Int>,
    activeTabId: Int,
    onSelectTab: (Int) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
) {
    val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
    // Same as the toolbar's FILES menu: the menu surface follows the app theme.
    MaterialTheme(colorScheme = MaterialTheme.colorScheme.copy(surface = colors.surface, surfaceContainer = colors.surface)) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        tabs.forEachIndexed { index, id ->
            val isActive = id == activeTabId
            DropdownMenuItem(
                text = {
                    Text(
                        stringResource(R.string.terminal_tab, index + 1),
                        color = if (isActive) colors.primary else colors.text,
                        fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    )
                },
                leadingIcon = { Icon(Icons.Default.Terminal, null, tint = if (isActive) colors.primary else colors.textSecondary) },
                onClick = { onSelectTab(id); onDismiss() },
            )
        }
        HorizontalDivider(color = colors.divider)
        DropdownMenuItem(
            text = { Text(stringResource(R.string.terminal_new), color = colors.text) },
            leadingIcon = { Icon(Icons.Default.Add, null, tint = colors.textSecondary) },
            enabled = tabs.size < MAX_TERMINAL_TABS,
            onClick = { onNewTab(); onDismiss() },
        )
        if (tabs.size > 1) {
            DropdownMenuItem(
                text = { Text(stringResource(R.string.terminal_close), color = colors.text) },
                leadingIcon = { Icon(Icons.Default.Close, null, tint = colors.textSecondary) },
                onClick = { onCloseTab(activeTabId); onDismiss() },
            )
        }
    }
    }
}

@Composable
private fun TerminalTabStrip(
    tabs: List<Int>,
    activeTabId: Int,
    onSelectTab: (Int) -> Unit,
    onNewTab: () -> Unit,
    onCloseTab: (Int) -> Unit,
    buttonScale: Float,
) {
    val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
    val height = (30 * buttonScale).dp
    val iconSz = (14 * buttonScale).dp
    val textSz = (12 * buttonScale).sp
    val closeDesc = stringResource(R.string.terminal_close)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
            .background(colors.surface)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { index, id ->
            val isActive = id == activeTabId
            val label = stringResource(R.string.terminal_tab, index + 1)
            Row(
                modifier = Modifier
                    .height(height - 6.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (isActive) colors.primary.copy(alpha = 0.22f) else colors.primary.copy(alpha = 0.06f))
                    .semantics { contentDescription = label }
                    .semantics { role = Role.Tab; selected = isActive; onClick { onSelectTab(id); true } }
                    .pointerInput(id) { detectTapGestures(onTap = { onSelectTab(id) }) }
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Terminal, null, tint = if (isActive) colors.primary else colors.textSecondary, modifier = Modifier.size(iconSz))
                Spacer(Modifier.width(4.dp))
                Text(
                    "${index + 1}",
                    color = if (isActive) colors.primary else colors.textSecondary,
                    fontSize = textSz,
                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                    maxLines = 1,
                )
                if (isActive) {
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        Icons.Default.Close,
                        closeDesc,
                        tint = colors.textSecondary,
                        modifier = Modifier
                            .size(iconSz)
                            .semantics { role = Role.Button; onClick(closeDesc) { onCloseTab(id); true } }
                            .pointerInput(id) { detectTapGestures(onTap = { onCloseTab(id) }) },
                    )
                }
            }
        }
        if (tabs.size < MAX_TERMINAL_TABS) {
            Box(
                modifier = Modifier
                    .size(height - 6.dp)
                    .clip(RoundedCornerShape(7.dp))
                    .background(colors.primary.copy(alpha = 0.06f))
                    .semantics(mergeDescendants = true) { role = Role.Button; onClick { onNewTab(); true } }
                    .pointerInput(Unit) { detectTapGestures(onTap = { onNewTab() }) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Default.Add, stringResource(R.string.terminal_new), tint = colors.textSecondary, modifier = Modifier.size(iconSz + 2.dp))
            }
        }
    }
}

// Mirrors EditorViewModel.MAX_TERMINALS.
private const val MAX_TERMINAL_TABS = 8

@Composable
private fun TerminalBtn(
    icon: ImageVector?,
    desc: String,
    tint: Color,
    onClick: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 44.dp,
    width: androidx.compose.ui.unit.Dp = size,
    iconSize: androidx.compose.ui.unit.Dp = 22.dp,
    text: String? = null,
    enabled: Boolean = true,
) {
    val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
    var isPressed by remember { mutableStateOf(false) }
    val currentEnabled by rememberUpdatedState(enabled)
    // The gesture detector below is keyed on Unit so it survives recomposition,
    // but the button's action changes when the toolbar reorders (e.g. Stop is
    // inserted where Paste was). rememberUpdatedState keeps the tap calling the
    // CURRENT onClick instead of the one captured on first composition.
    val currentOnClick by rememberUpdatedState(onClick)
    // Buttons press-in slightly for tactile feedback.
    val scale by animateFloatAsState(if (isPressed) 0.9f else 1f, label = "press")

    // Subtle chip background so plain icons read as tappable buttons; it
    // darkens on press.
    val chipBg by animateColorAsState(
        if (isPressed) colors.primary.copy(alpha = 0.22f) else colors.primary.copy(alpha = 0.08f),
        label = "chipBg"
    )

    Box(
        modifier = Modifier
            .size(width = width, height = size)
            .scale(scale)
            // A button for TalkBack and Switch Access too (the tap detector alone is not one).
            .semantics(mergeDescendants = true) {
                role = Role.Button
                if (enabled) onClick(desc) { currentOnClick(); true }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        if (!currentEnabled) return@detectTapGestures
                        isPressed = true
                        try { awaitRelease() } finally { isPressed = false }
                    },
                    onTap = { if (currentEnabled) currentOnClick() }
                )
            }
            .alpha(if (enabled) 1f else 0.35f)
            .semantics { if (!enabled) disabled() },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(size * 0.82f)
                .clip(RoundedCornerShape(9.dp))
                .background(chipBg),
            contentAlignment = Alignment.Center
        ) {
            if (text != null) {
                androidx.compose.material3.Text(text, color = tint, fontSize = (iconSize.value * 0.55f).sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold, maxLines = 1)
            } else if (icon != null) {
                Icon(icon, desc, tint = tint, modifier = Modifier.size(iconSize))
            }
        }
    }
}

/**
 * A random order of 0 until [size] for one round of tips. When [previousLast] is
 * given, the round does not start with it, so the same tip never shows twice in
 * a row across rounds.
 */
internal fun shuffledRound(size: Int, previousLast: Int?, random: kotlin.random.Random = kotlin.random.Random): List<Int> {
    val order = (0 until size).shuffled(random).toMutableList()
    if (size > 1 && order.first() == previousLast) {
        val swapWith = 1 + random.nextInt(size - 1)
        order[0] = order[swapWith].also { order[swapWith] = order[0] }
    }
    return order
}

/**
 * News-ticker strip shown while Debian and the compilers are being installed.
 * It lives outside the terminal, so it never races apt for the cursor. Slots
 * alternate between the live status (short, updates in place) and a tip
 * (longer, scrolls as a marquee).
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun InstallTicker(status: String?) {
    val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
    val tips = androidx.compose.ui.res.stringArrayResource(R.array.ticker_tips).toList()
    var slot by remember { mutableIntStateOf(0) }
    // Tips in random order, each shown once per round before any repeats.
    var order by remember { mutableStateOf(shuffledRound(tips.size, previousLast = null)) }
    var pos by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            val tipSlot = slot % 2 == 1
            delay(if (tipSlot) 9000L else 5000L)
            if (tipSlot) {
                if (pos + 1 < order.size) pos++ else {
                    order = shuffledRound(tips.size, previousLast = order.last())
                    pos = 0
                }
            }
            slot++
        }
    }
    val showStatus = slot % 2 == 0 && status != null
    val text = if (showStatus) status.orEmpty() else tips[order[pos]]
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface)
            // Not a live region: it changes with every package and TalkBack read each one out.
            .semantics { contentDescription = text },
    ) {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth().height(2.dp),
            color = colors.primary,
            trackColor = colors.divider,
        )
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                if (showStatus) Icons.Default.Terminal else Icons.Default.TipsAndUpdates,
                null,
                tint = colors.primary,
                modifier = Modifier.size(16.dp),
            )
            Spacer(Modifier.width(8.dp))
            androidx.compose.animation.AnimatedContent(
                targetState = text,
                transitionSpec = {
                    (androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn()) togetherWith
                        (androidx.compose.animation.slideOutVertically { -it } + androidx.compose.animation.fadeOut())
                },
                contentKey = { if (showStatus) "status" else it },
                label = "ticker",
                modifier = Modifier.weight(1f),
            ) { shown ->
                Text(
                    shown,
                    color = colors.text,
                    fontSize = 12.sp,
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 800),
                )
            }
        }
    }
}
