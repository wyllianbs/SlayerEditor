package com.slayereditor.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.slayereditor.app.R
import com.slayereditor.app.data.DockPosition
import com.slayereditor.app.data.Language
import com.slayereditor.app.ui.about.AboutSheet
import com.slayereditor.app.ui.dialogs.NewFileDialog
import com.slayereditor.app.ui.dialogs.SaveAsDialog
import com.slayereditor.app.ui.editor.CodeEditor
import com.slayereditor.app.ui.editor.EditorTabBar
import com.slayereditor.app.ui.editor.KeyboardSuppressionProvider
import com.slayereditor.app.ui.filetree.FileTreeDrawer
import com.slayereditor.app.ui.settings.SettingsSheet
import com.slayereditor.app.ui.terminal.DockableLayout
import com.slayereditor.app.ui.terminal.TerminalPanel
import com.slayereditor.app.ui.theme.SlayerTheme
import com.slayereditor.app.ui.theme.fontFamilyFromName
import com.slayereditor.app.ui.theme.scanSystemFonts
import com.slayereditor.app.ui.toolbar.EditorToolbar
import kotlinx.coroutines.launch
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.ui.graphics.vector.ImageVector

@Composable
fun SlayerEditorApp(
    modifier: Modifier = Modifier,
    viewModel: EditorViewModel = viewModel(),
) {
    val state by viewModel.state.collectAsState()
    val activeDiagnostics by viewModel.activeDiagnostics.collectAsState()
    val scope = rememberCoroutineScope()
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val context = LocalContext.current
    // Strings from the resources of the current configuration (the in-app language).
    val resources = androidx.compose.ui.platform.LocalResources.current
    val rootfsDir = remember { viewModel.rootfsDir() }
    var totalHeight by remember { mutableFloatStateOf(0f) }
    var totalWidth by remember { mutableFloatStateOf(0f) }
    var containerOrigin by remember { mutableStateOf(Offset.Zero) }
    var headerBlockPx by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current

    var showNewFileDialog by remember { mutableStateOf(false) }
    var findBarVisible by remember { mutableStateOf(false) }
    var findReplaceMode by remember { mutableStateOf(false) }
    var buildGroupsTabId by remember { mutableStateOf<String?>(null) }
    var showSaveAsDialog by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showAbout by remember { mutableStateOf(false) }

    state.toastMessage?.let { msg ->
        androidx.compose.runtime.LaunchedEffect(msg) {
            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            viewModel.clearToast()
        }
    }
    var showHelp by remember { mutableStateOf(false) }
    var showFileBrowser by remember { mutableStateOf(false) }
    var showFolderPicker by remember { mutableStateOf(false) }
    var newFolderParent by remember { mutableStateOf<String?>(null) }
    var showRecent by remember { mutableStateOf(false) }
    var moveSource by remember { mutableStateOf<java.io.File?>(null) }
    // A tab with unsaved edits the user asked to close: ask before discarding them.
    var pendingCloseTabId by remember { mutableStateOf<String?>(null) }
    fun requestCloseTab(id: String) {
        if (state.tabs.find { it.id == id }?.isModified == true) pendingCloseTabId = id
        else viewModel.closeTab(id)
    }
    // A new terminal panel (and WebView) each time the page's process dies.
    var terminalGeneration by remember { mutableIntStateOf(0) }
    // Keys typed into the terminal belong to the shell (Ctrl+C, Ctrl+R, Ctrl+W...),
    // not to the editor shortcuts below.
    var terminalHasFocus by remember { mutableStateOf(false) }
    // The find/replace fields have focus: text shortcuts (Ctrl+C/V/X/A/Z/Y) are theirs.
    var findBarHasFocus by remember { mutableStateOf(false) }
    fun fileForTab(id: String?): java.io.File? =
        state.tabs.find { it.id == id }?.filePath?.let { java.io.File(viewModel.rootfsDir(), it.removePrefix("/")) }
    // Folder of the active tab's saved file (e.g. "/root/SlayerEditor/foo"); "/root"
    // when there is no open tab or it hasn't been saved yet. Used to open file/folder
    // dialogs where the user is working, instead of always at the project root.
    fun activeFileDir(): String {
        val fp = state.tabs.find { it.id == state.activeTabId }?.filePath
        return if (fp != null && fp.contains('/')) fp.substringBeforeLast('/').ifEmpty { "/" } else "/root"
    }

    var isDraggingDock by remember { mutableStateOf(false) }
    var targetDockPosition by remember { mutableStateOf<DockPosition?>(null) }

    val effectiveKeyboardEnabled = !state.isScreenKeyboardLocked
    val effectiveHideAssistantBar = state.hideAssistantBar || state.isScreenKeyboardLocked

    // Screen keyboard locked: hide it if it is up. The fields themselves never open it
    // while locked (see LockableOutlinedTextField), so there is nothing to undo later.
    val imeContext = LocalContext.current
    val imeView = androidx.compose.ui.platform.LocalView.current
    androidx.compose.runtime.LaunchedEffect(state.isScreenKeyboardLocked) {
        val activity = imeContext as? android.app.Activity ?: return@LaunchedEffect
        val imm = imeContext.getSystemService(android.content.Context.INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
        if (state.isScreenKeyboardLocked) {
            activity.window.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN)
            imm.hideSoftInputFromWindow(imeView.windowToken, 0)
            androidx.core.view.WindowCompat.getInsetsController(activity.window, imeView)
                .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
        }
    }
    // The interface language follows the view model's, whatever changed it: Settings, a
    // loaded profile or Reset. Android 8-12 forget it when the process ends; MainActivity
    // applies the saved one again at start, so this is a no-op then.
    androidx.compose.runtime.LaunchedEffect(state.appLanguage) {
        val lang = state.appLanguage
        val wanted = if (lang == "system") androidx.core.os.LocaleListCompat.getEmptyLocaleList()
            else androidx.core.os.LocaleListCompat.forLanguageTags(lang.replace("-r", "-"))
        if (androidx.appcompat.app.AppCompatDelegate.getApplicationLocales() != wanted) {
            androidx.appcompat.app.AppCompatDelegate.setApplicationLocales(wanted)
        }
    }
    // Every opening of the drawer lists the folder again: files made in the terminal
    // (touch, git clone) show up without having to save something first.
    var drawerOpens by remember { mutableIntStateOf(0) }
    androidx.compose.runtime.LaunchedEffect(drawerState) {
        androidx.compose.runtime.snapshotFlow { drawerState.targetValue }.collect { if (it == DrawerValue.Open) drawerOpens++ }
    }
    val projectDir = remember(state.defaultProjectDir) { viewModel.projectDirectory() }
    // The fonts come from Debian (a walk of its font folders, then the font file): read off
    // the main thread. Meanwhile the editor keeps the font it has (or one already loaded).
    val editorFont by androidx.compose.runtime.produceState(
        com.slayereditor.app.ui.theme.cachedFontFamily(state.fontFamily) ?: androidx.compose.ui.text.font.FontFamily.Monospace,
        state.fontFamily, rootfsDir,
    ) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { fontFamilyFromName(state.fontFamily, rootfsDir) }
    }
    val terminalFontFile by androidx.compose.runtime.produceState<String?>(null, state.terminalFontFamily, rootfsDir) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            scanSystemFonts(rootfsDir).find { it.displayName == state.terminalFontFamily }?.filePath
        }
    }

    KeyboardSuppressionProvider(
        hideKeyboard = !effectiveKeyboardEnabled,
        hideAssistantBar = effectiveHideAssistantBar
    ) {
        SlayerTheme(darkTheme = state.isDarkTheme, themePreset = state.themePreset) {
            ModalNavigationDrawer(
                drawerState = drawerState,
                drawerContent = {
                    FileTreeDrawer(
                        projectDir = projectDir,
                        refreshKey = (state.saveCount * 31 + state.tabs.size) * 31 + drawerOpens,
                        onFileOpen = { file ->
                            viewModel.openFile(file)
                            scope.launch { drawerState.close() }
                        },
                        onFileDelete = { file ->
                            viewModel.deleteFile(file)
                        },
                        onFileShare = { file ->
                            viewModel.shareFile(file)
                        },
                        onFileRename = { file, newName ->
                            viewModel.renameFile(file, newName)
                        },
                        onNewFolder = { dir ->
                            newFolderParent = "/" + dir.toRelativeString(viewModel.rootfsDir()).trimStart('/')
                        },
                        onFileMove = { file -> moveSource = file },
                        buttonScale = state.buttonScale,
                        topInset = with(density) { headerBlockPx.toDp() },
                    )
                },
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                Column(
                    modifier = modifier
                        // The editor, gutter and terminal tags show as resource ids to
                        // UI Automator (the emulator tests); TalkBack is not affected.
                        .semantics { testTagsAsResourceId = true }
                        // System bars include the caption bar of a desktop/freeform window,
                        // which otherwise covers the toolbar (Android 15+ draws it over the app).
                        .systemBarsPadding()
                        .imePadding()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            if (terminalHasFocus) return@onPreviewKeyEvent false
                            val ctrl = event.isCtrlPressed
                            val shift = event.isShiftPressed
                            val textKey = event.key == Key.C || event.key == Key.V || event.key == Key.X ||
                                event.key == Key.A || event.key == Key.Z || event.key == Key.Y
                            if (findBarHasFocus && ctrl && textKey) return@onPreviewKeyEvent false
                            when {
                                // Editor font size, like browsers and code editors: Ctrl + = (or +), Ctrl + −, Ctrl + 0.
                                ctrl && (event.key == Key.Equals || event.key == Key.Plus || event.key == Key.NumPadAdd) -> {
                                    viewModel.setFontSize(state.fontSize + 1f); true
                                }
                                ctrl && (event.key == Key.Minus || event.key == Key.NumPadSubtract) -> {
                                    viewModel.setFontSize(state.fontSize - 1f); true
                                }
                                ctrl && !shift && (event.key == Key.Zero || event.key == Key.NumPad0) -> {
                                    viewModel.setFontSize(EditorUiState().fontSize); true
                                }
                                ctrl && !shift && event.key == Key.S -> { viewModel.save(); true }
                                ctrl && shift && event.key == Key.S -> { showSaveAsDialog = true; true }
                                ctrl && !shift && event.key == Key.Z -> { viewModel.undo(); true }
                                ctrl && shift && event.key == Key.Z -> { viewModel.redo(); true }
                                ctrl && event.key == Key.Y -> { viewModel.redo(); true }
                                ctrl && !shift && event.key == Key.F -> { findReplaceMode = false; findBarVisible = true; true }
                                ctrl && shift && event.key == Key.F -> { viewModel.formatDocument(); true }
                                ctrl && !shift && event.key == Key.H -> { findReplaceMode = true; findBarVisible = true; true }
                                ctrl && !shift && event.key == Key.X -> { viewModel.cutSelection(); true }
                                ctrl && !shift && event.key == Key.C -> { viewModel.copySelection(); true }
                                ctrl && !shift && event.key == Key.V -> { viewModel.pasteClipboard(); true }
                                ctrl && !shift && event.key == Key.A -> { viewModel.selectAll(); true }
                                ctrl && !shift && event.key == Key.N -> { showNewFileDialog = true; true }
                                ctrl && !shift && event.key == Key.O -> { showFileBrowser = true; true }
                                ctrl && shift && event.key == Key.O -> { showFolderPicker = true; true }
                                ctrl && !shift && event.key == Key.W -> { state.activeTabId?.let { requestCloseTab(it) }; true }
                                ctrl && !shift && event.key == Key.R -> { viewModel.run(); true }
                                ctrl && shift && event.key == Key.R -> { viewModel.runInteractive(); true }
                                ctrl && !shift && event.key == Key.K -> { viewModel.toggleScreenKeyboardLock(); true }
                                ctrl && !shift && event.key == Key.T -> { viewModel.toggleTheme(); true }
                                ctrl && event.key == Key.Comma -> { showSettings = true; true }
                                ctrl && shift && event.key == Key.L -> { viewModel.toggleLspForActiveTab(); true }
                                ctrl && !shift && event.key == Key.E -> { showRecent = true; true }
                                else -> false
                            }
                        }
                        .onGloballyPositioned { containerOrigin = it.localToWindow(Offset.Zero) }
                        .onSizeChanged { size ->
                            totalHeight = size.height.toFloat()
                            totalWidth = size.width.toFloat()
                        },
                ) {
                    val activeTab = state.tabs.find { it.id == state.activeTabId }

                    Column(modifier = Modifier.onGloballyPositioned {
                        headerBlockPx = it.localToWindow(Offset.Zero).y + it.size.height.toFloat()
                    }) {
                    EditorToolbar(
                        isDarkTheme = state.isDarkTheme,
                        isScreenKeyboardLocked = state.isScreenKeyboardLocked,
                        onUndoClick = viewModel::undo,
                        onRedoClick = viewModel::redo,
                        onFindClick = { findReplaceMode = false; findBarVisible = true },
                        onReplaceClick = { findReplaceMode = true; findBarVisible = true },
                        onCutClick = viewModel::cutSelection,
                        onCopyClick = viewModel::copySelection,
                        onPasteClick = viewModel::pasteClipboard,
                        onSelectAllClick = viewModel::selectAll,
                        onFormatClick = viewModel::formatDocument,
                        isLspEnabled = viewModel.isLspEnabledForActiveTab(),
                        onToggleLsp = viewModel::toggleLspForActiveTab,
                        canUndo = state.canUndo,
                        canRedo = state.canRedo,
                        onRunClick = viewModel::run,
                        onInteractiveClick = viewModel::runInteractive,
                        onSaveClick = viewModel::save,
                        onSaveAsClick = { showSaveAsDialog = true },
                        onNewFileClick = { showNewFileDialog = true },
                        onOpenFileClick = { showFileBrowser = true },
                        onOpenFolderClick = { showFolderPicker = true },
                        onNewFolderClick = { newFolderParent = activeFileDir().takeIf { it != "/root" } ?: state.defaultProjectDir },
                        onOpenRecentClick = { showRecent = true },
                        onMoveFileClick = {
                            val f = fileForTab(state.activeTabId)
                            if (f == null) android.widget.Toast.makeText(context, resources.getString(R.string.build_groups_save_first), android.widget.Toast.LENGTH_SHORT).show()
                            else moveSource = f
                        },
                        onCloseFileClick = { state.activeTabId?.let { requestCloseTab(it) } },
                        onSettingsClick = { showSettings = true },
                        onScreenKeyboardLockToggle = viewModel::toggleScreenKeyboardLock,
                        onAboutClick = { showAbout = true },
                        onHelpClick = { showHelp = true },
                        onThemeToggle = viewModel::toggleTheme,
                        order = state.toolbarOrder,
                        overflow = state.toolbarOverflow,
                        spacing = state.toolbarSpacing,
                        spacerMin = state.toolbarSpacerMin,
                        spacingAuto = state.toolbarSpacingAuto,
                        onEffectiveSpacing = viewModel::reportToolbarSpacing,
                        uiScale = state.uiScale,
                        buttonScale = state.buttonScale,
                    )

                    EditorTabBar(
                        tabs = state.tabs,
                        activeTabId = state.activeTabId,
                        onTabSelected = viewModel::selectTab,
                        onTabClosed = { id -> requestCloseTab(id) },
                        onTabRenamed = viewModel::renameTab,
                        onTabReorder = viewModel::reorderTabs,
                        onTabShare = { viewModel.shareCode() },
                        onTabSaveAsTemplate = { id ->
                            viewModel.saveActiveAsTemplate()
                            val lang = state.tabs.find { it.id == id }?.let { it.customLanguageName ?: it.language.displayName } ?: ""
                            android.widget.Toast.makeText(context, resources.getString(R.string.template_saved, lang), android.widget.Toast.LENGTH_SHORT).show()
                        },
                        onTabMove = { id ->
                            val f = fileForTab(id)
                            if (f == null) android.widget.Toast.makeText(context, resources.getString(R.string.build_groups_save_first), android.widget.Toast.LENGTH_SHORT).show()
                            else moveSource = f
                        },
                        onTabBuildGroups = { id ->
                            val tab = state.tabs.find { it.id == id }
                            val ext = tab?.fileName?.substringAfterLast('.', "")?.lowercase() ?: ""
                            when {
                                tab?.filePath == null ->
                                    android.widget.Toast.makeText(context, resources.getString(R.string.build_groups_save_first), android.widget.Toast.LENGTH_SHORT).show()
                                !com.slayereditor.app.ui.editor.RunSources.isMultiFile(ext) ->
                                    android.widget.Toast.makeText(context, resources.getString(R.string.build_groups_not_applicable), android.widget.Toast.LENGTH_SHORT).show()
                                else -> buildGroupsTabId = id
                            }
                        },
                        onMenuClick = { scope.launch { drawerState.open() } },
                        onNewTab = { showNewFileDialog = true },
                        buttonScale = state.buttonScale,
                    )

                    if (findBarVisible && activeTab != null) {
                        com.slayereditor.app.ui.editor.FindReplaceBar(
                            value = state.activeTextFieldValue,
                            onValueChange = { viewModel.onTextChange(activeTab.id, it) },
                            showReplace = findReplaceMode,
                            onClose = { findBarVisible = false; findBarHasFocus = false },
                            modifier = Modifier.onFocusChanged { findBarHasFocus = it.hasFocus },
                        )
                    } else if (findBarHasFocus) {
                        SideEffect { findBarHasFocus = false }
                    }
                    }

                    DockableLayout(
                        dockPosition = state.dockPosition,
                        terminalRatio = state.terminalRatio,
                        onDockChange = viewModel::setDockPosition,
                        onDividerDrag = { delta ->
                            val total = if (state.dockPosition.isVertical) totalHeight else totalWidth
                            viewModel.adjustTerminalRatio(delta, total)
                        },
                        editorContent = { mod ->
                            if (activeTab != null) {
                                key(activeTab.id) {
                                CodeEditor(
                                    value = state.activeTextFieldValue,
                                    onValueChange = { viewModel.onTextChange(activeTab.id, it) },
                                    language = activeTab.language,
                                    fontSize = state.fontSize,
                                    fontFamily = editorFont,
                                    onFontSizeChange = viewModel::setFontSize,
                                    isKeyboardEnabled = effectiveKeyboardEnabled,
                                    hideAssistantBar = effectiveHideAssistantBar,
                                    showLineNumbers = state.showLineNumbers,
                                    wordWrap = state.wordWrap,
                                    editorCursorBlink = state.cursorBlinkMode != com.slayereditor.app.data.CursorBlinkMode.TERMINAL_ONLY &&
                                            state.cursorBlinkMode != com.slayereditor.app.data.CursorBlinkMode.NONE,
                                    codeCompletionEnabled = state.codeCompletionEnabled,
                                    autoClosingPairsEnabled = state.autoClosingPairsEnabled,
                                    codeFoldingEnabled = state.codeFoldingEnabled,
                                    bracketMatchingEnabled = state.bracketMatchingEnabled,
                                    tabSize = activeTab?.tabWidth ?: state.tabSize,
                                    diagnostics = activeDiagnostics,
                                    requestCompletion = viewModel::lspCompletion,
                                    completionTriggers = viewModel::lspTriggerCharacters,
                                    modifier = mod,
                                )
                                }
                            } else {
                                Box(mod)
                            }
                        },
                        terminalContent = { mod ->
                            key(terminalGeneration) {
                            TerminalPanel(
                                events = viewModel.terminalEvents,
                                snapshot = viewModel::terminalSnapshot,
                                tabs = state.terminalTabs,
                                activeTabId = state.activeTerminalId,
                                onSelectTab = viewModel::selectTerminalTab,
                                onNewTab = viewModel::newTerminalTab,
                                onCloseTab = viewModel::closeTerminalTab,
                                // Nothing to interrupt while Debian is set up, and the first-run
                                // compiler install must not be cut short.
                                stopEnabled = state.isRunning && !state.isSettingUp && !state.isInstallingCompilers,
                                terminalFontSize = state.terminalFontSize,
                                onTerminalFontSizeChange = viewModel::setTerminalFontSize,
                                onRendererGone = { terminalGeneration++ },
                                terminalFontFamily = state.terminalFontFamily,
                                terminalFontFilePath = terminalFontFile,
                                hideAssistantBar = effectiveHideAssistantBar,
                                cursorBlinkMode = state.cursorBlinkMode,
                                isScreenKeyboardLocked = state.isScreenKeyboardLocked,
                                isDraggingDock = isDraggingDock,
                                onDockDragStart = {
                                    isDraggingDock = true
                                    targetDockPosition = null
                                },
                                onDockDrag = { absPos ->
                                    // Finger position relative to the editor area.
                                    val px = absPos.x - containerOrigin.x
                                    val py = absPos.y - containerOrigin.y
                                    val w = totalWidth
                                    val h = totalHeight
                                    if (w > 0f && h > 0f) {
                                        // Magnetic edge band: entering this margin near an
                                        // edge snaps to that side. Hysteresis widens the band
                                        // for the already-selected target so it "sticks".
                                        val base = minOf(w, h) * 0.22f
                                        val cur = targetDockPosition
                                        fun band(side: DockPosition) =
                                            if (cur == side) base * 1.6f else base
                                        val nearTop = py < band(DockPosition.TOP)
                                        val nearBottom = py > h - band(DockPosition.BOTTOM)
                                        val nearLeft = px < band(DockPosition.LEFT)
                                        val nearRight = px > w - band(DockPosition.RIGHT)
                                        // Distance into each edge (how deep past its band).
                                        targetDockPosition = when {
                                            // keep the current target while still near it (sticky)
                                            cur == DockPosition.TOP && nearTop -> DockPosition.TOP
                                            cur == DockPosition.BOTTOM && nearBottom -> DockPosition.BOTTOM
                                            cur == DockPosition.LEFT && nearLeft -> DockPosition.LEFT
                                            cur == DockPosition.RIGHT && nearRight -> DockPosition.RIGHT
                                            // otherwise pick the nearest edge the finger is in
                                            nearTop && py <= px && py <= (w - px) -> DockPosition.TOP
                                            nearBottom && (h - py) <= px && (h - py) <= (w - px) -> DockPosition.BOTTOM
                                            nearLeft && px <= py && px <= (h - py) -> DockPosition.LEFT
                                            nearRight && (w - px) <= py && (w - px) <= (h - py) -> DockPosition.RIGHT
                                            nearTop -> DockPosition.TOP
                                            nearBottom -> DockPosition.BOTTOM
                                            nearLeft -> DockPosition.LEFT
                                            nearRight -> DockPosition.RIGHT
                                            else -> null
                                        }
                                    }
                                },
                                onDockDragEnd = {
                                    isDraggingDock = false
                                    targetDockPosition?.let { viewModel.setDockPosition(it) }
                                    targetDockPosition = null
                                },
                                onStopClick = viewModel::stop,
                                onClearClick = viewModel::clearTerminal,
                                onTerminalInput = viewModel::onTerminalInput,
                                onResize = viewModel::onTerminalResize,
                                buttonScale = state.terminalButtonScale,
                                consoleSpacing = state.consoleSpacing,
                                consoleSpacerMin = state.consoleSpacerMin,
                                // Only real installs: every launch also briefly "sets up" proot.
                                installing = (state.isSettingUp && state.installStatus != null) || state.isInstallingCompilers,
                                installStatus = state.installStatus,
                                consoleSpacingAuto = state.consoleSpacingAuto,
                                onConsoleEffectiveSpacing = viewModel::reportConsoleSpacing,
                                consoleOrder = state.consoleOrder,
                                consoleOverflow = state.consoleOverflow,
                                modifier = mod.onFocusChanged { terminalHasFocus = it.hasFocus },
                            )
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                AnimatedVisibility(
                    visible = isDraggingDock,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.fillMaxSize()
                ) {
                    Box(modifier = Modifier.fillMaxSize().padding(4.dp)) {
                        DockIndicator(
                            icon = Icons.Default.KeyboardArrowUp,
                            isTarget = targetDockPosition == DockPosition.TOP,
                            isCurrent = state.dockPosition == DockPosition.TOP,
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 100.dp)
                                .fillMaxWidth()
                                .height(40.dp)
                        )
                        DockIndicator(
                            icon = Icons.Default.KeyboardArrowDown,
                            isTarget = targetDockPosition == DockPosition.BOTTOM,
                            isCurrent = state.dockPosition == DockPosition.BOTTOM,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(40.dp)
                        )
                        DockIndicator(
                            icon = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                            isTarget = targetDockPosition == DockPosition.LEFT,
                            isCurrent = state.dockPosition == DockPosition.LEFT,
                            modifier = Modifier
                                .align(Alignment.CenterStart)
                                .fillMaxHeight()
                                .width(40.dp)
                        )
                        DockIndicator(
                            icon = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                            isTarget = targetDockPosition == DockPosition.RIGHT,
                            isCurrent = state.dockPosition == DockPosition.RIGHT,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .fillMaxHeight()
                                .width(40.dp)
                        )
                    }
                }
                }
            }

            if (showNewFileDialog) {
                // Looked up in Debian each time it opens, off the main thread: the dialog
                // comes up with the answer, some milliseconds later.
                val languages by produceState<List<NewFileLang>?>(null) { value = viewModel.languagesForNewFile() }
                languages?.let { offered ->
                    NewFileDialog(
                        onDismiss = { showNewFileDialog = false },
                        onCreate = { fileName, customLangName ->
                            viewModel.newTab(fileName, customLangName)
                            showNewFileDialog = false
                        },
                        isKeyboardEnabled = effectiveKeyboardEnabled,
                        languages = offered,
                        customLanguages = state.customLanguages.map { it.name to it.extension },
                        onAddCustomLanguage = viewModel::addCustomLanguage,
                    )
                }
            }

            buildGroupsTabId?.let { id ->
                val tab = state.tabs.find { it.id == id }
                val filePath = tab?.filePath
                if (tab == null || filePath == null) {
                    buildGroupsTabId = null
                } else {
                    com.slayereditor.app.ui.dialogs.BuildGroupsDialog(
                        groups = state.buildGroups,
                        rootfsDir = viewModel.rootfsDir(),
                        browsePath = filePath.substringBeforeLast('/'),
                        activeFilePath = filePath,
                        onSave = { name, files -> viewModel.saveBuildGroup(name, files) },
                        onDelete = { name -> viewModel.deleteBuildGroup(name) },
                        onDismiss = { buildGroupsTabId = null },
                        isKeyboardEnabled = effectiveKeyboardEnabled,
                    )
                }
            }

            if (showSaveAsDialog) {
                val activeTab = state.tabs.find { it.id == state.activeTabId }
                if (activeTab != null) {
                    SaveAsDialog(
                        currentName = activeTab.fileName,
                        onDismiss = { showSaveAsDialog = false },
                        onSave = { newName ->
                            viewModel.saveAs(newName)
                            showSaveAsDialog = false
                        },
                        isKeyboardEnabled = effectiveKeyboardEnabled,
                        rootfsDir = viewModel.rootfsDir(),
                        defaultProotPath = state.defaultProjectDir,
                        onSaveToPath = { path, name ->
                            viewModel.saveAsToPath(path, name)
                            showSaveAsDialog = false
                        },
                        wouldReplace = viewModel::saveAsWouldReplace,
                    )
                }
            }

            if (showFileBrowser) {
                com.slayereditor.app.ui.dialogs.FileBrowserDialog(
                    rootfsDir = viewModel.rootfsDir(),
                    // Open where the active file lives; "/root" when nothing is open/saved.
                    initialPath = activeFileDir(),
                    onDismiss = { showFileBrowser = false },
                    onFileSelected = { file ->
                        viewModel.openFile(file)
                        showFileBrowser = false
                    },
                )
            }

            if (showFolderPicker) {
                com.slayereditor.app.ui.dialogs.FileBrowserDialog(
                    rootfsDir = viewModel.rootfsDir(),
                    initialPath = state.defaultProjectDir,
                    onDismiss = { showFolderPicker = false },
                    onFileSelected = {},
                    pickDirectory = true,
                    onDirectorySelected = { dir ->
                        val proot = "/" + dir.toRelativeString(viewModel.rootfsDir()).trimStart('/')
                        viewModel.setDefaultProjectDir(proot)
                        showFolderPicker = false
                    },
                )
            }

            newFolderParent?.let { parent ->
                com.slayereditor.app.ui.dialogs.NewFolderDialog(
                    rootfsDir = viewModel.rootfsDir(),
                    defaultPath = parent,
                    isKeyboardEnabled = effectiveKeyboardEnabled,
                    onDismiss = { newFolderParent = null },
                    onCreate = { path, name ->
                        val ok = viewModel.createFolder(path, name)
                        if (!ok) android.widget.Toast.makeText(context, resources.getString(R.string.new_folder_failed), android.widget.Toast.LENGTH_SHORT).show()
                        newFolderParent = null
                    },
                )
            }

            moveSource?.let { src ->
                com.slayereditor.app.ui.dialogs.FileBrowserDialog(
                    rootfsDir = viewModel.rootfsDir(),
                    initialPath = state.defaultProjectDir,
                    title = resources.getString(R.string.move_to, src.name),
                    onDismiss = { moveSource = null },
                    onFileSelected = {},
                    pickDirectory = true,
                    onDirectorySelected = { dir ->
                        val target = "/" + dir.toRelativeString(viewModel.rootfsDir()).trimStart('/')
                        val ok = viewModel.moveFile(src, target)
                        if (!ok) android.widget.Toast.makeText(context, resources.getString(R.string.move_failed), android.widget.Toast.LENGTH_SHORT).show()
                        moveSource = null
                    },
                )
            }

            if (showRecent) {
                com.slayereditor.app.ui.dialogs.RecentFilesDialog(
                    recent = state.recentFiles,
                    isKeyboardEnabled = effectiveKeyboardEnabled,
                    onOpen = { path -> viewModel.openFileFromProotPath(path); showRecent = false },
                    onClear = { viewModel.clearRecentFiles() },
                    onDismiss = { showRecent = false },
                )
            }

            if (showSettings) {
                SettingsSheet(
                    state = state,
                    languageFlags = state.languageFlags,
                    onDismiss = { showSettings = false },
                    onFontSizeChange = viewModel::setFontSize,
                    onFontFamilyChange = viewModel::setFontFamily,
                    onTerminalFontFamilyChange = viewModel::setTerminalFontFamily,
                    onTerminalFontSizeChange = viewModel::setTerminalFontSize,
                    onToggleLineNumbers = viewModel::toggleLineNumbers,
                    onToggleWordWrap = viewModel::toggleWordWrap,
                    onToggleAssistantBar = viewModel::toggleAssistantBar,
                    onLanguageFlagsChange = viewModel::setLanguageFlags,
                    onResetDefaults = viewModel::resetDefaults,
                    onResetLinuxConfigs = viewModel::resetLinuxConfigs,
                    onResetLinuxEnvironment = viewModel::resetLinuxEnvironment,
                    onLanguageToolConfigChange = viewModel::setLanguageToolConfig,
                    onDetectLanguages = {
                        viewModel.detectLanguagesNow { n ->
                            val msg = when {
                                n < 0 -> resources.getString(R.string.detect_languages_not_ready)
                                n == 0 -> resources.getString(R.string.detect_languages_none)
                                else -> resources.getQuantityString(R.plurals.detect_languages_added, n, n)
                            }
                            android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                        }
                    },
                    onManagePackages = viewModel::openPackageManager,
                    onSetTemplate = viewModel::setTemplate,
                    onClearTemplate = viewModel::clearTemplate,
                    templateDefault = { lang -> viewModel.defaultTemplateFor(lang, null) },
                    lsp = com.slayereditor.app.ui.settings.LspSettingsActions(
                        presetsFor = viewModel::lspPresetsFor,
                        serverFor = { key -> viewModel.lspServerFor(key) },
                        customKey = viewModel::customLspKey,
                        onEnabledChange = viewModel::setLspEnabled,
                        onPresetChange = viewModel::setLspPreset,
                        onCustomChange = viewModel::setLspCustomCommands,
                        onInitOptionsChange = viewModel::setLspInitOptions,
                        onInstall = viewModel::installLsp,
                        onCheck = { key -> viewModel.checkLspInstalled(key) },
                        onDismissInstall = viewModel::dismissLspInstallRequest,
                        onRequestRemove = viewModel::requestLspRemoval,
                        onRemove = viewModel::removeLsp,
                        onDismissRemove = viewModel::dismissLspRemoveRequest,
                        onAcceptSuggestion = viewModel::acceptLspSuggestion,
                        onDismissSuggestion = viewModel::dismissLspSuggestion,
                        initOptionsHint = viewModel::defaultInitOptions,
                    ),
                    onThemePresetChange = viewModel::setThemePreset,
                    onUiScaleChange = viewModel::setUiScale,
                    onAddCustomLanguage = viewModel::addCustomLanguage,
                    onRemoveCustomLanguage = viewModel::removeCustomLanguage,
                    onUpdateCustomLanguageFlags = viewModel::updateCustomLanguageFlags,
                    onUpdateCustomLanguage = viewModel::updateCustomLanguage,
                    onCursorBlinkModeChange = viewModel::setCursorBlinkMode,
                    onToolbarOrderChange = viewModel::setToolbarOrder,
                    onToolbarOverflowChange = viewModel::setToolbarOverflow,
                    onConsoleOrderChange = viewModel::setConsoleOrder,
                    onConsoleOverflowChange = viewModel::setConsoleOverflow,
                    onDefaultProjectDirChange = viewModel::setDefaultProjectDir,
                    onToggleCodeCompletion = viewModel::toggleCodeCompletion,
                    onToggleAutoClosingPairs = viewModel::toggleAutoClosingPairs,
                    onToggleCodeFolding = viewModel::toggleCodeFolding,
                    onToggleBracketMatching = viewModel::toggleBracketMatching,
                    onToggleAutoFormat = viewModel::toggleAutoFormat,
                    onAutoDetectIndentChange = viewModel::setAutoDetectIndent,
                    onIndentModeChange = viewModel::setIndentMode,
                    onTabSizeChange = viewModel::setTabSize,
                    onToolbarSpacingChange = viewModel::setToolbarSpacing,
                    onConsoleSpacingChange = viewModel::setConsoleSpacing,
                    onToolbarSpacerMinChange = viewModel::setToolbarSpacerMin,
                    onConsoleSpacerMinChange = viewModel::setConsoleSpacerMin,
                    onToolbarSpacingAutoChange = viewModel::setToolbarSpacingAuto,
                    onConsoleSpacingAutoChange = viewModel::setConsoleSpacingAuto,
                    onBlockDestructiveCommandsChange = viewModel::setBlockDestructiveCommands,
                    onButtonScaleChange = viewModel::setButtonScale,
                    onTerminalButtonScaleChange = viewModel::setTerminalButtonScale,
                    onSaveProfile = viewModel::saveProfile,
                    onLoadProfile = viewModel::loadProfile,
                    onDeleteProfile = viewModel::deleteProfile,
                    rootfsDir = rootfsDir,
                    // Applied by the effect on state.appLanguage (above), like a profile's.
                    onAppLanguageChange = viewModel::setAppLanguage,
                )
            }
            if (showHelp) {
                com.slayereditor.app.ui.about.HelpSheet(onDismiss = { showHelp = false })
            }
            if (showAbout) {
                AboutSheet(
                    onDismiss = { showAbout = false },
                    isKeyboardEnabled = effectiveKeyboardEnabled,
                    reportAvailable = remember { viewModel.hasDiagnosticReport() },
                    onSendReport = viewModel::sendLatestDiagnosticReport,
                )
            }


            if (!showSettings) {
                state.lspSuggestKey?.let { key ->
                    val presets = viewModel.lspPresetsFor(key)
                    val suggestPreset = presets.firstOrNull()
                    if (suggestPreset != null) {
                        val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
                        androidx.compose.material3.AlertDialog(
                            onDismissRequest = viewModel::dismissLspSuggestion,
                            containerColor = colors.surface,
                            title = { Text(stringResource(R.string.lsp_suggest_title), color = colors.text) },
                            text = { Text(stringResource(R.string.lsp_suggest_message, suggestPreset.label), color = colors.text, fontSize = 13.sp) },
                            confirmButton = {
                                androidx.compose.material3.TextButton(onClick = viewModel::acceptLspSuggestion) {
                                    Text(stringResource(R.string.lsp_suggest_accept), color = colors.primary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                                }
                            },
                            dismissButton = {
                                androidx.compose.material3.TextButton(onClick = viewModel::dismissLspSuggestion) {
                                    Text(stringResource(R.string.lsp_suggest_dismiss), color = colors.textSecondary)
                                }
                            },
                        )
                    }
                }
                state.lspInstallRequest?.let { key ->
                    val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
                    val lspActions = com.slayereditor.app.ui.settings.LspSettingsActions(
                        serverFor = { k -> viewModel.lspServerFor(k) },
                        onInstall = viewModel::installLsp,
                        onDismissInstall = viewModel::dismissLspInstallRequest,
                    )
                    com.slayereditor.app.ui.settings.LspInstallDialog(key, lspActions, colors)
                }
            }

            if (state.recoveryLevel > 0) {
                val colors = com.slayereditor.app.ui.theme.SlayerTheme.colors
                val hasReport = remember { viewModel.hasFreshDiagnosticReport() }
                val body = buildString {
                    append(stringResource(when {
                        state.recoveryBySafeStart -> R.string.recovery_body_safe_start
                        state.recoveryLevel == 1 -> R.string.recovery_body_tabs
                        state.recoveryLevel == 2 -> R.string.recovery_body_reset
                        else -> R.string.recovery_body_reset_all
                    }))
                    state.recoveredDir?.let { append("\n\n").append(stringResource(R.string.recovery_body_saved, it)) }
                    if (hasReport) append("\n\n").append(stringResource(R.string.recovery_body_report))
                }
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = viewModel::dismissRecoveryNotice,
                    containerColor = colors.surface,
                    title = { Text(stringResource(if (state.recoveryBySafeStart) R.string.shortcut_safe_start else R.string.recovery_title), color = colors.text) },
                    text = { Text(body, color = colors.text, fontSize = 13.sp) },
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = viewModel::dismissRecoveryNotice) {
                            Text(stringResource(R.string.recovery_ok), color = colors.primary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        }
                    },
                    dismissButton = if (hasReport) {
                        {
                            androidx.compose.material3.TextButton(onClick = viewModel::sendFreshDiagnosticReport) {
                                Text(stringResource(R.string.recovery_share_report), color = colors.textSecondary)
                            }
                        }
                    } else null,
                )
            }

            pendingCloseTabId?.let { closeId ->
                val colors = SlayerTheme.colors
                val closing = state.tabs.find { it.id == closeId }
                if (closing == null) {
                    pendingCloseTabId = null
                } else {
                    androidx.compose.material3.AlertDialog(
                        onDismissRequest = { pendingCloseTabId = null },
                        containerColor = colors.surface,
                        title = { Text(stringResource(R.string.unsaved_close_title, closing.fileName), color = colors.text) },
                        text = { Text(stringResource(R.string.unsaved_close_body), color = colors.text, fontSize = 13.sp) },
                        confirmButton = {
                            androidx.compose.material3.TextButton(onClick = {
                                pendingCloseTabId = null
                                viewModel.saveTabAndClose(closeId)
                            }) {
                                Text(stringResource(R.string.save), color = colors.primary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                            }
                        },
                        dismissButton = {
                            Row {
                                androidx.compose.material3.TextButton(onClick = { pendingCloseTabId = null }) {
                                    Text(stringResource(R.string.cancel), color = colors.textSecondary)
                                }
                                androidx.compose.material3.TextButton(onClick = {
                                    pendingCloseTabId = null
                                    viewModel.closeTab(closeId)
                                }) {
                                    Text(stringResource(R.string.unsaved_discard), color = colors.textSecondary)
                                }
                            }
                        },
                    )
                }
            }

            state.diskConflict?.let { conflict ->
                val colors = SlayerTheme.colors
                androidx.compose.material3.AlertDialog(
                    onDismissRequest = viewModel::dismissDiskConflict,
                    containerColor = colors.surface,
                    title = { Text(stringResource(R.string.disk_conflict_title, conflict.fileName), color = colors.text) },
                    text = { Text(stringResource(R.string.disk_conflict_body), color = colors.text, fontSize = 13.sp) },
                    // The file's text is the safe choice: Undo brings the tab's own text back.
                    confirmButton = {
                        androidx.compose.material3.TextButton(onClick = viewModel::loadFileText) {
                            Text(stringResource(R.string.disk_conflict_load), color = colors.primary, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                        }
                    },
                    // No Row around the two: the dialog wraps its buttons one by one, and in German
                    // (or with a large font) they do not fit side by side.
                    dismissButton = {
                        androidx.compose.material3.TextButton(onClick = viewModel::dismissDiskConflict) {
                            Text(stringResource(R.string.cancel), color = colors.textSecondary)
                        }
                        androidx.compose.material3.TextButton(onClick = viewModel::keepTabText) {
                            Text(stringResource(R.string.disk_conflict_keep), color = colors.textSecondary)
                        }
                    },
                )
            }

            if (state.showPackageDialog) {
                com.slayereditor.app.ui.install.PackageManagerDialog(
                    // Checked once per opening, not on every recomposition (it looks at the disk).
                    installed = remember { viewModel.installedPackageIds() },
                    isKeyboardEnabled = effectiveKeyboardEnabled,
                    onDismiss = viewModel::dismissPackageDialog,
                    onInstall = viewModel::confirmPackageInstall,
                )
            }
        }
    }
}

@Composable
private fun DockIndicator(
    icon: ImageVector,
    isTarget: Boolean,
    isCurrent: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = SlayerTheme.colors
    // The indicator is a compact pill centered in its edge slot, matching the
    // app's chip style: subtle by default, filled with the accent when it is
    // the active drop target.
    val bgColor = when {
        isTarget -> colors.primary
        isCurrent -> colors.primary.copy(alpha = 0.18f)
        else -> colors.surface.copy(alpha = 0.85f)
    }
    val borderColor = when {
        isTarget -> colors.primary
        isCurrent -> colors.primary.copy(alpha = 0.4f)
        else -> colors.divider
    }
    val iconColor = if (isTarget) colors.background else colors.text
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Surface(
            color = bgColor,
            shape = RoundedCornerShape(12.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
            modifier = Modifier.size(if (isTarget) 52.dp else 44.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    icon,
                    null,
                    tint = iconColor,
                    modifier = Modifier.size(if (isTarget) 28.dp else 24.dp),
                )
            }
        }
    }
}
