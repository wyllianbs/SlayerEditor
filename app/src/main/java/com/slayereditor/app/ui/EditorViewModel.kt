package com.slayereditor.app.ui

import android.app.Application
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.slayereditor.app.ui.editor.CodeTemplates
import com.slayereditor.app.ui.editor.EditOps
import com.slayereditor.app.ui.editor.Indentation
import com.slayereditor.app.ui.editor.LanguageCatalog
import com.slayereditor.app.ui.editor.RunSources
import com.slayereditor.app.ui.install.InstallCatalog
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.slayereditor.app.data.CursorBlinkMode
import com.slayereditor.app.data.ToolbarItem
import com.slayereditor.app.data.ConsoleItem
import com.slayereditor.app.data.DiskConflict
import com.slayereditor.app.data.DockPosition
import com.slayereditor.app.data.EditorTab
import com.slayereditor.app.data.Language
import com.slayereditor.app.data.SaveAction
import com.slayereditor.app.R
import com.slayereditor.app.CrashGuard
import com.slayereditor.app.InstallService
import com.slayereditor.app.engine.AppStrings
import com.slayereditor.app.engine.FileOps
import com.slayereditor.app.engine.FileVersion
import com.slayereditor.app.engine.LinuxEnvironmentManager
import com.slayereditor.app.engine.TerminalChunk
import com.slayereditor.app.engine.TerminalHub
import com.slayereditor.app.engine.TerminalSnapshot
import com.slayereditor.app.engine.lsp.LspCompletion
import com.slayereditor.app.engine.lsp.LspConfig
import com.slayereditor.app.engine.lsp.LspDiagnostic
import com.slayereditor.app.engine.lsp.LspInstallState
import com.slayereditor.app.engine.lsp.LspManager
import com.slayereditor.app.engine.lsp.LspPreset
import com.slayereditor.app.engine.lsp.LspServerSpec
import com.slayereditor.app.engine.lsp.LspText
import com.slayereditor.app.engine.TerminalManager
import com.slayereditor.app.engine.TextCodec
import com.slayereditor.app.ui.settings.LanguageDefaults
import com.slayereditor.app.ui.settings.LanguageFlags
import com.slayereditor.app.ui.settings.LanguageToolConfig
import com.slayereditor.app.ui.theme.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A language offered in New File: a built-in (customName null) or a custom one. */
data class NewFileLang(val label: String, val defaultName: String, val customName: String?)

data class EditorUiState(
    // No default tab: the starter file is opened in an installed language once the
    // environment is ready (openStarterIfNeeded), so nothing offers a language that
    // is not installed.
    val tabs: List<EditorTab> = emptyList(),
    val activeTabId: String? = null,
    val activeTextFieldValue: TextFieldValue = TextFieldValue(),
    val terminalOutput: String = "",
    val isRunning: Boolean = false,
    val isInteractiveMode: Boolean = false,
    // How Stop leaves the current REPL: a command like ":quit" (Kotlin), or null to
    // send Ctrl+D (EOF), which exits Python, Node, irb, php and R. Runtime only.
    val interactiveQuit: String? = null,
    val isSettingUp: Boolean = false,
    // First-run compiler install (apt) is running in the terminal. Runtime only.
    val isInstallingCompilers: Boolean = false,
    // What the Debian setup / first compiler install is doing now, for the ticker. Runtime only.
    val installStatus: String? = null,
    // The package-selection popup is open (first run, or opened from Settings). Runtime only.
    val showPackageDialog: Boolean = false,
    // This start recovered from a crash or freeze (CrashGuard level, 0 = none), and where
    // unsaved tabs were written. Runtime only.
    val recoveryLevel: Int = 0,
    val recoveredDir: String? = null,
    // The recovery was the user's Safe start, not a crash or freeze. Runtime only.
    val recoveryBySafeStart: Boolean = false,
    // Size of the active terminal in characters, as the shell sees it. Runtime only.
    val terminalCols: Int = 0,
    val terminalRows: Int = 0,
    val isInstallingPackages: Boolean = false,
    val dockPosition: DockPosition = DockPosition.BOTTOM,
    // Terminal starts with 2/3 of the space, so the first-run install is easy to follow.
    val terminalRatio: Float = 2f / 3f,
    val isDarkTheme: Boolean = true,
    val themePreset: ThemePreset = ThemePreset.CATPPUCCIN,
    val fontSize: Float = 14f,
    val fontFamily: String = "Hack",
    val terminalFontFamily: String = "Hack",
    val terminalFontSize: Float = 12f,
    val showLineNumbers: Boolean = true,
    val wordWrap: Boolean = false,
    val hideAssistantBar: Boolean = true,
    val canUndo: Boolean = false,
    val canRedo: Boolean = false,
    val saveCount: Int = 0,
    val languageFlags: LanguageFlags = LanguageFlags(),
    val languageToolConfigs: Map<String, LanguageToolConfig> = emptyMap(),
    val uiScale: Float = 1f,
    val customLanguages: List<CustomLanguage> = emptyList(),
    val cursorBlinkMode: CursorBlinkMode = CursorBlinkMode.FOCUSED,
    val isScreenKeyboardLocked: Boolean = false,
    val blockDestructiveCommands: Boolean = true,
    val savedProfiles: List<String> = emptyList(),
    val activeProfile: String? = null,
    val buttonScale: Float = 1f,
    val terminalButtonScale: Float = 1f,
    val toolbarSpacing: Float = 1f,
    val consoleSpacing: Float = 1f,
    val toolbarSpacerMin: Float = 0f,
    val consoleSpacerMin: Float = 0f,
    val toolbarSpacingAuto: Boolean = true,
    val consoleSpacingAuto: Boolean = true,
    // Spacing actually applied by each bar (the computed one while automatic).
    // Runtime only, reported by the toolbars; never persisted.
    val toolbarSpacingEffective: Float = 1f,
    val consoleSpacingEffective: Float = 1f,
    val appLanguage: String = "system",
    val toolbarOrder: List<ToolbarItem> = ToolbarItem.DEFAULT,
    val toolbarOverflow: Set<ToolbarItem> = ToolbarItem.DEFAULT_OVERFLOW,
    val consoleOrder: List<ConsoleItem> = ConsoleItem.DEFAULT,
    val consoleOverflow: Set<ConsoleItem> = ConsoleItem.DEFAULT_OVERFLOW,
    val defaultProjectDir: String = "/root/SlayerEditor",
    val codeCompletionEnabled: Boolean = true,
    val autoClosingPairsEnabled: Boolean = true,
    val codeFoldingEnabled: Boolean = true,
    val bracketMatchingEnabled: Boolean = true,
    val autoDetectIndent: Boolean = true,
    val indentMode: String = "tabs",
    val tabSize: Int = 4,
    // Per-language starter content for new files, keyed by templateKey (Language.name
    // or "custom:<name>"). Empty means the built-in Hello World is used.
    val languageTemplates: Map<String, String> = emptyMap(),
    // Optional build groups: when the file being run belongs to a group, only that
    // group's files are compiled (C/C++/Go/Java). See [BuildGroup].
    val buildGroups: List<BuildGroup> = emptyList(),
    // Recently opened files (full proot paths), most recent first.
    val recentFiles: List<String> = emptyList(),
    // Terminal tabs: session ids in display order, and the one shown.
    val terminalTabs: List<Int> = emptyList(),
    val activeTerminalId: Int = 0,
    // Language servers: per language key (Language.name, or "custom:<name>").
    val lspConfigs: Map<String, LspConfig> = emptyMap(),
    val lspInstallStates: Map<String, LspInstallState> = emptyMap(),
    /** Language key whose server install the user is asked to confirm. */
    val lspInstallRequest: String? = null,
    /** Language key whose server removal the user is asked to confirm. */
    val lspRemoveRequest: String? = null,
    val lspRunning: Set<String> = emptySet(),
    /** Language key for which the LSP setup suggestion popup is shown. */
    val lspSuggestKey: String? = null,
    /** Language keys the user dismissed the LSP suggestion for (don't ask again). */
    val lspSuggestDismissed: Set<String> = emptySet(),
    val autoFormatOnSave: Boolean = false,
    val toastMessage: String? = null,
    val diskConflict: DiskConflict? = null,
)

/**
 * A named set of source files (full proot paths) compiled together by Run. When the
 * file being run is one of [files], only these files are built — they may live in
 * different folders.
 */
data class BuildGroup(
    val name: String,
    val files: List<String>,
)

data class CustomLanguage(
    val name: String,
    // The command used to compile/run a file (e.g. "rustc"); falls back to [name]
    // for configs saved before the tool was a separate field.
    val tool: String = "",
    val extension: String = "",
    val flags: String = "",
    // true when [tool] compiles to a binary that must then be run (e.g. rustc),
    // so Run does "tool flags file -o /tmp/slayer_out && /tmp/slayer_out".
    val compiled: Boolean = true,
) {
    val runTool: String get() = tool.ifBlank { name }
}

class EditorViewModel(application: Application) : AndroidViewModel(application) {
    private val _state = MutableStateFlow(EditorUiState())
    val state: StateFlow<EditorUiState> = _state.asStateFlow()

    private val strings = AppStrings(application) { _state.value.appLanguage }
    private val linuxManager = LinuxEnvironmentManager(application, strings)
    private val terminals = TerminalHub(viewModelScope, strings)
    val terminalEvents: SharedFlow<TerminalChunk> = terminals.events
    fun terminalSnapshot(): TerminalSnapshot = terminals.snapshot()

    // Session id -> generation of its running shell loop (a tab opened during setup
    // starts later; a loop from before an environment reset never blocks a new one).
    private val shellLoops = mutableMapOf<Int, Int>()
    private val debuggable = application.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0
    private val lsp = LspManager(
        viewModelScope,
        startProcess = { command -> linuxManager.startProotProcess("exec $command") },
        // Server chatter (clangd logs every request) only in debug builds.
        log = { if (debuggable) android.util.Log.d("LSP", it) },
    )

    private var restoredTerminalCount = 1
    private var restoredActiveTerminalIndex = 0

    // Written on the main thread, also read from IO (persistState from language detection).
    private val textFieldValues: MutableMap<String, TextFieldValue> = java.util.concurrent.ConcurrentHashMap()
    // Per-tab undo/redo (grouped typing, caret restored); see UndoHistory.
    private val histories = mutableMapOf<String, com.slayereditor.app.ui.editor.UndoHistory>()
    private fun historyOf(tabId: String) = histories.getOrPut(tabId) { com.slayereditor.app.ui.editor.UndoHistory() }

    private val prefs: SharedPreferences =
        application.getSharedPreferences("slayer_editor", Context.MODE_PRIVATE)

    // What only holds for this install. Android's backup brings the settings above into a new
    // install, and "already asked" would come along without the permission itself; this file
    // stays out of the backup (backup_rules.xml, data_extraction_rules.xml).
    private val installPrefs: SharedPreferences =
        application.getSharedPreferences("slayer_health", Context.MODE_PRIVATE)

    // Each tab's text, in its own file: see SessionStore (not in the prefs, not backed up).
    private val sessionStore = com.slayereditor.app.engine.SessionStore(File(application.filesDir, "session"))

    private var madeProjectDir: File? = null
    private val projectDir: File
        get() {
            val rootfs = linuxManager.rootfsDir
            val dir = File(rootfs, _state.value.defaultProjectDir.removePrefix("/"))
            // Created once per path rather than with a disk call on every use.
            if (dir != madeProjectDir || !dir.isDirectory) { dir.mkdirs(); madeProjectDir = dir }
            return dir
        }

    private companion object {
        const val MAX_TERMINALS = 8
        const val DEFAULT_PROJECT_DIR = "/root/SlayerEditor"
        // Readline: go to the end of the line and erase it, so text the user left at the
        // prompt does not end up in front of a command the app types.
        const val CLEAR_LINE = "\u0005\u0015"
        // Installs are over after this many checks in a row without one.
        const val IDLE_CHECKS = 3
        // The terminal quiet for this long: whatever the command changed is written.
        const val FILE_CHECK_DELAY_MS = 500L
        const val LSP_INSTALL_TIMEOUT_MS = 30L * 60 * 1000
        // Larger files are refused: the editor re-lays out and re-highlights the whole text.
        const val MAX_OPEN_BYTES = 1L * 1024 * 1024
        const val MAX_OPEN_LABEL = "1 MB"
        // Bigger texts are shared as a file (see shareCode).
        const val MAX_SHARED_TEXT = 100_000
        // Set once the installed languages have been auto-detected, so removals stick.
        const val LANGS_DETECTED_KEY = "languagesDetected"
        // Catalog languages the user removed in Settings: New File does not bring them back.
        const val LANGS_REMOVED_KEY = "languagesRemoved"
        // Set once the starter file has been offered, so an empty tab bar is kept as the user left it.
        const val STARTER_OPENED_KEY = "starterOpened"
        const val REPORT_EMAIL = "wyllianbs@gmail.com"
        // In-app review bookkeeping (see ReviewPolicy).
        const val FIRST_USE_KEY = "firstUseMs"
        const val REVIEW_RUNS_KEY = "reviewRuns"
        const val REVIEW_LAST_ASK_KEY = "reviewLastAskMs"
        const val REVIEW_RUNS_AT_ASK_KEY = "reviewRunsAtAsk"
        // The notification permission was asked for once in this install (see
        // maybeAskNotificationPermission); kept in installPrefs.
        const val NOTIFICATION_ASKED_KEY = "notificationPermissionAsked"
        // A program entry point: C/C++ `int|void main(`, Go `func main(`. Comments
        // are stripped first so a `// main()` note is not mistaken for a definition.
        val C_MAIN = Regex("""\b(?:int|void)\s+main\s*\(""")
        val GO_MAIN = Regex("""\bfunc\s+main\s*\(""")
    }

    /**
     * Adds the languages installed in Debian (Rust, Go, Ruby, …) as custom languages,
     * once, after the package install is done. Idempotent and gated by a flag so a
     * language the user later removes is not added back on the next launch.
     */
    @Synchronized
    private fun maybeDetectLanguages() {
        if (prefs.getBoolean(LANGS_DETECTED_KEY, false)) return
        if (!linuxManager.isPackagesInstalled()) return
        runDetection()
    }

    private fun removedLanguages(): Set<String> = prefs.getStringSet(LANGS_REMOVED_KEY, null).orEmpty()

    /**
     * Detects and adds installed languages; returns how many were added. The ones the user
     * removed come back only with [bringBack] (asked for in Settings, or a new install).
     */
    @Synchronized
    private fun runDetection(bringBack: Boolean = true): Int {
        val st = _state.value
        if (bringBack) prefs.edit { remove(LANGS_REMOVED_KEY) }
        val detected = LanguageCatalog.detect(
            isInstalled = linuxManager::isToolInstalled,
            existingNames = st.customLanguages.map { it.name }.toSet() + removedLanguages(),
            existingExtensions = st.customLanguages.map { it.extension }.toSet(),
            reservedExtensions = Language.BUILT_IN.map { it.extension }.toSet(),
        )
        if (detected.isNotEmpty()) {
            _state.update { it.copy(customLanguages = it.customLanguages + detected) }
        }
        prefs.edit { putBoolean(LANGS_DETECTED_KEY, true) }
        if (detected.isNotEmpty()) persistState()
        return detected.size
    }

    /**
     * On-demand detection from Settings. Runs even if the one-time pass already
     * happened, so tools installed later (via apt) can be picked up. [onDone] gets
     * the number added on the main thread, or -1 when the environment isn't ready.
     */
    fun detectLanguagesNow(onDone: (Int) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val count = if (linuxManager.isPackagesInstalled()) runDetection() else -1
            withContext(Dispatchers.Main) { onDone(count) }
        }
    }

    // Bumped to end the current shell session loops (e.g. while resetting the environment).
    @Volatile private var shellGeneration = 0
    // How often the terminals are checked for apt/pip/npm while the app is on screen, and the
    // least time between two texts of the install notification. Tests make them shorter.
    private val installPollMs = 2_000L
    private val installNoticeMs = 1_000L
    // The installs and removals of language servers running now, each its own process.
    private val lspProcesses: MutableSet<Process> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private var installWatchJob: kotlinx.coroutines.Job? = null
    private var installDoneJob: kotlinx.coroutines.Job? = null

    // Everything init (and the coroutines it starts) uses must exist before it runs:
    // Kotlin initializes properties in declaration order, so these sit above init.
    private val persistLock = Any()
    private val persistCounter = java.util.concurrent.atomic.AtomicLong()
    private var persistedVersion = 0L
    private var lastPersistedJson: String? = null
    private var installStatusJob: kotlinx.coroutines.Job? = null
    // What each tab's file held when it was opened or last saved: undo back to it is not a
    // change (savedTexts), and saving gives untouched lines their original indentation
    // back (diskOriginals). Written from IO, read on the main thread.
    private val savedTexts: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap()
    private val diskOriginals: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap()

    // One at a time reads or writes the files of the open tabs, or a save would take the
    // write of another one (Save, then Run) for a change made outside the editor.
    private val diskMutex = Mutex()
    // Each tab's file as last looked at (time and size): the check that runs after every
    // command in the terminal only reads the files that changed.
    private val diskStamps: MutableMap<String, String> = java.util.concurrent.ConcurrentHashMap()

    // Each terminal tab's isRunning collector, cancelled when the tab closes.
    private val runningCollectors = java.util.concurrent.ConcurrentHashMap<Int, kotlinx.coroutines.Job>()
    // Folder (proot path) -> (its modification time, "c" or "cpp"): the language of a .h,
    // asked on every state change (each key typed) by the LSP sync started in init. The
    // folder is listed again only when a file was added, removed or renamed in it.
    private val headerLanguages = java.util.concurrent.ConcurrentHashMap<String, Pair<Long, String>>()
    // The activity is on screen (MainActivity onStart/onStop): nothing new can be typed otherwise.
    private val appVisible = MutableStateFlow(true)
    @Volatile private var installServiceOn = false
    private val _notificationPermissionWanted = MutableStateFlow(false)
    /** True while the activity should ask for the notification permission (Android 13+), once resumed. */
    val notificationPermissionWanted: StateFlow<Boolean> = _notificationPermissionWanted
    // Files being read right now, so a double tap does not open two tabs.
    private val opening: MutableSet<String> = java.util.Collections.synchronizedSet(HashSet())
    private val _reviewRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Emits when the activity should show Google Play's in-app review sheet. */
    val reviewRequests: SharedFlow<Unit> = _reviewRequests

    /** Diagnostics of the document in the active tab. */
    val activeDiagnostics: StateFlow<List<LspDiagnostic>> =
        combine(_state, lsp.mergedDiagnostics) { s, all ->
            val tab = s.tabs.find { it.id == s.activeTabId }
            val key = tab?.let { lspKeyFor(it) }
            if (tab == null || s.lspConfigs[key]?.enabled != true) emptyList()
            else all[LspText.normalizeUri(lspUriFor(tab))] ?: emptyList()
        }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        restoreState()
        settleAppLanguage()
        // Existing installs (saved session, Debian ready) already had their starter file.
        if (!prefs.contains(STARTER_OPENED_KEY)) {
            prefs.edit { putBoolean(STARTER_OPENED_KEY, prefs.contains("ui_state") && linuxManager.isPackagesInstalled()) }
        }
        if (!prefs.contains(FIRST_USE_KEY)) prefs.edit { putLong(FIRST_USE_KEY, System.currentTimeMillis()) }
        migrateProjectFiles()
        CrashGuard.stateSummary = ::diagnosticSummary
        applyPendingRecovery()

        // Already-installed environments (and manually installed tools) get detected
        // once on startup; maybeDetectLanguages() self-gates until packages are ready.
        viewModelScope.launch(Dispatchers.IO) { maybeDetectLanguages() }

        viewModelScope.launch(Dispatchers.IO) {
            _state.map { it.blockDestructiveCommands }.distinctUntilChanged().collect { enabled ->
                linuxManager.setShellGuardEnabled(enabled)
            }
        }

        startLspSync()
        watchInstalls()
        followInstallsInNotification()
        // The font list (a walk of /usr/share/fonts) is read here, not on the main thread.
        viewModelScope.launch(Dispatchers.IO) { com.slayereditor.app.ui.theme.scanSystemFonts(linuxManager.rootfsDir) }

        // Recreate the terminal tabs the user had open (their shells start once Linux is ready).
        repeat(restoredTerminalCount.coerceIn(1, MAX_TERMINALS)) { openTerminalSession(activate = false) }
        _state.update { s ->
            s.copy(activeTerminalId = s.terminalTabs.getOrElse(restoredActiveTerminalIndex) { s.terminalTabs.first() })
        }

        viewModelScope.launch {
            @OptIn(FlowPreview::class)
            _state.debounce(500).collect { persistState() }
        }
        // Files change by commands in the terminal (which end in output, the prompt at least)
        // or while the app was away: that is when the open tabs are compared with them.
        viewModelScope.launch(Dispatchers.Default) {
            @OptIn(FlowPreview::class)
            merge(terminals.events.filter { appVisible.value }.map { }, appVisible.filter { it }.map { })
                .debounce(FILE_CHECK_DELAY_MS).collect { followOpenFiles() }
        }

        // Already-installed environment with no open tab: offer a starter file.
        if (linuxManager.isPackagesInstalled()) openStarterIfNeeded()

        initializeLinux()
    }

    private fun restoreState() {
        val json = prefs.getString("ui_state", null)
        if (json != null) {
            try {
                val obj = JSONObject(json)
                val restoredTabs = mutableListOf<EditorTab>()
                val tabsArr = obj.optJSONArray("tabs")
                if (tabsArr != null) {
                    for (i in 0 until tabsArr.length()) {
                        val t = tabsArr.getJSONObject(i)
                        val lang = try { Language.valueOf(t.getString("language")) } catch (_: Exception) { Language.TEXT }
                        val id = t.getString("id")
                        val savedPath = t.optString("filePath", "").takeIf { it.isNotEmpty() }
                        // The text lives in the session store; sessions saved before 4.0.3 kept
                        // it in this JSON. A tab whose text is lost reopens its file, if any.
                        // "content" in the JSON: a session from before 4.0.3, or a tab whose text
                        // could not be written to session/ (it is the newer one then).
                        val content = t.optString("content", "").takeIf { t.has("content") }
                            ?: sessionStore.load(id)
                            ?: savedPath?.let { p ->
                                runCatching {
                                    File(linuxManager.rootfsDir, p.removePrefix("/")).takeIf { it.length() <= MAX_OPEN_BYTES }
                                        ?.let { f -> TextCodec.decode(f.readBytes()).first }
                                }.getOrNull()
                            }
                            ?: continue
                        val tab = EditorTab(
                            id = id,
                            fileName = t.getString("fileName"),
                            language = lang,
                            content = content,
                            isModified = t.optBoolean("isModified", false),
                            filePath = savedPath,
                            customLanguageName = t.optString("customLanguageName", "").takeIf { it.isNotEmpty() },
                            indentWithTabs = t.optBoolean("indentWithTabs", false),
                            tabWidth = t.optInt("tabWidth", 0).takeIf { it in 1..8 },
                            charset = t.optString("charset", "").takeIf { it.isNotEmpty() },
                            diskVersion = t.optString("diskVersion", "").takeIf { it.isNotEmpty() },
                        )
                        restoredTabs.add(tab)
                        textFieldValues[tab.id] = TextFieldValue(tab.content)
                        if (!tab.isModified && tab.filePath != null) savedTexts[tab.id] = tab.content
                    }
                }
                val activeId = obj.optString("activeTabId", "")
                    .takeIf { id -> id.isNotEmpty() && restoredTabs.any { it.id == id } }
                val activeValue = activeId?.let { textFieldValues[it] } ?: TextFieldValue("")

                val customLangs = mutableListOf<CustomLanguage>()
                val clArr = obj.optJSONArray("customLanguages")
                if (clArr != null) {
                    for (i in 0 until clArr.length()) {
                        val cl = clArr.getJSONObject(i)
                        val clName = cl.getString("name")
                        customLangs.add(CustomLanguage(clName, cl.optString("tool", clName), cl.optString("extension", ""), cl.optString("flags", ""), cl.optBoolean("compiled", false)))
                    }
                }

                val flags = languageFlagsFromJson(obj.optJSONObject("languageFlags")) ?: LanguageFlags()
                val toolConfigs = toolConfigsFromJson(obj.optJSONObject("languageToolConfigs"))

                val profiles = mutableListOf<String>()
                val profArr = obj.optJSONArray("savedProfiles")
                if (profArr != null) {
                    for (i in 0 until profArr.length()) profiles.add(profArr.getString(i))
                }

                _state.update {
                    it.copy(
                        tabs = restoredTabs.ifEmpty { it.tabs },
                        activeTabId = activeId ?: it.tabs.firstOrNull()?.id,
                        activeTextFieldValue = if (restoredTabs.isNotEmpty()) activeValue else it.activeTextFieldValue,
                        isDarkTheme = obj.optBoolean("isDarkTheme", true),
                        themePreset = try { ThemePreset.valueOf(obj.getString("themePreset")) } catch (_: Exception) { ThemePreset.CATPPUCCIN },
                        fontSize = obj.optDouble("fontSize", 14.0).toFloat(),
                        fontFamily = obj.optString("fontFamily", "Hack"),
                        terminalFontFamily = obj.optString("terminalFontFamily", "Hack"),
                        terminalFontSize = obj.optDouble("terminalFontSize", 12.0).toFloat(),
                        showLineNumbers = obj.optBoolean("showLineNumbers", true),
                        wordWrap = obj.optBoolean("wordWrap", false),
                        hideAssistantBar = obj.optBoolean("hideAssistantBar", true),
                        uiScale = obj.optDouble("uiScale", 1.0).toFloat(),
                        dockPosition = try { DockPosition.valueOf(obj.getString("dockPosition")) } catch (_: Exception) { DockPosition.BOTTOM },
                        terminalRatio = obj.optDouble("terminalRatio", 2.0 / 3.0).toFloat(),
                        cursorBlinkMode = try { CursorBlinkMode.valueOf(obj.getString("cursorBlinkMode")) } catch (_: Exception) { CursorBlinkMode.FOCUSED },
                        languageFlags = flags,
                        languageToolConfigs = toolConfigs,
                        customLanguages = customLangs,
                        isScreenKeyboardLocked = obj.optBoolean("isScreenKeyboardLocked", false),
                        blockDestructiveCommands = obj.optBoolean("blockDestructiveCommands", true),
                        savedProfiles = profiles,
                        activeProfile = obj.optString("activeProfile", "").takeIf { it.isNotEmpty() && it in profiles },
                        buttonScale = obj.optDouble("buttonScale", 1.0).toFloat(),
                        terminalButtonScale = obj.optDouble("terminalButtonScale", obj.optDouble("buttonScale", 1.0)).toFloat(),
                        toolbarSpacing = obj.optDouble("toolbarSpacing", 1.0).toFloat(),
                        consoleSpacing = obj.optDouble("consoleSpacing", 1.0).toFloat(),
                        toolbarSpacerMin = obj.optDouble("toolbarSpacerMin", 0.0).toFloat(),
                        consoleSpacerMin = obj.optDouble("consoleSpacerMin", 0.0).toFloat(),
                        toolbarSpacingAuto = obj.optBoolean("toolbarSpacingAuto", true),
                        consoleSpacingAuto = obj.optBoolean("consoleSpacingAuto", true),
                        appLanguage = prefs.getString("app_language", null) ?: obj.optString("appLanguage", "system"),
                        toolbarOrder = run {
                            val arr = obj.optJSONArray("toolbarOrder")
                            if (arr != null) {
                                val names = ArrayList<String>(arr.length())
                                for (i in 0 until arr.length()) names.add(arr.getString(i))
                                ToolbarItem.fromNames(names)
                            } else ToolbarItem.DEFAULT
                        },
                        toolbarOverflow = run {
                            val arr = obj.optJSONArray("toolbarOverflow")
                            if (arr != null) {
                                val names = ArrayList<String>(arr.length())
                                for (i in 0 until arr.length()) names.add(arr.getString(i))
                                ToolbarItem.overflowFromNames(names) ?: ToolbarItem.DEFAULT_OVERFLOW
                            } else ToolbarItem.DEFAULT_OVERFLOW
                        },
                        consoleOrder = obj.optJSONArray("consoleOrder")?.let { ConsoleItem.fromNames(jsonNames(it)) }
                            ?: ConsoleItem.DEFAULT,
                        consoleOverflow = obj.optJSONArray("consoleOverflow")?.let { ConsoleItem.overflowFromNames(jsonNames(it)) }
                            ?: ConsoleItem.DEFAULT_OVERFLOW,
                        defaultProjectDir = FileOps.projectDirOrNull(obj.optString("defaultProjectDir", DEFAULT_PROJECT_DIR)) ?: DEFAULT_PROJECT_DIR,
                        codeCompletionEnabled = obj.optBoolean("codeCompletionEnabled", true),
                        autoClosingPairsEnabled = obj.optBoolean("autoClosingPairsEnabled", true),
                        codeFoldingEnabled = obj.optBoolean("codeFoldingEnabled", true),
                        bracketMatchingEnabled = obj.optBoolean("bracketMatchingEnabled", true),
                        autoDetectIndent = obj.optBoolean("autoDetectIndent", true),
                        indentMode = obj.optString("indentMode", if (obj.optBoolean("useSpacesForTab", false)) "spaces" else "tabs"),
                        tabSize = obj.optInt("tabSize", 4),
                        languageTemplates = run {
                            val tObj = obj.optJSONObject("languageTemplates")
                            if (tObj != null) buildMap { tObj.keys().forEach { k -> put(k, tObj.getString(k)) } }
                            else emptyMap()
                        },
                        buildGroups = run {
                            val arr = obj.optJSONArray("buildGroups")
                            if (arr == null) emptyList()
                            else (0 until arr.length()).map { i ->
                                val g = arr.getJSONObject(i)
                                val fArr = g.optJSONArray("files")
                                val rawFiles = if (fArr != null) (0 until fArr.length()).map { fArr.getString(it) } else emptyList()
                                // Pre-1.0.26 groups stored a dir + bare file names; join them into full paths.
                                val oldDir = g.optString("dir", "")
                                val files = if (oldDir.isNotEmpty())
                                    rawFiles.map { if (it.startsWith("/")) it else oldDir.trimEnd('/') + "/" + it }
                                else rawFiles
                                BuildGroup(g.getString("name"), files)
                            }
                        },
                        autoFormatOnSave = obj.optBoolean("autoFormatOnSave", false),
                        lspSuggestDismissed = run {
                            val arr = obj.optJSONArray("lspSuggestDismissed")
                            if (arr == null) emptySet() else (0 until arr.length()).map { arr.getString(it) }.toSet()
                        },
                        recentFiles = run {
                            val arr = obj.optJSONArray("recentFiles")
                            if (arr == null) emptyList() else (0 until arr.length()).map { arr.getString(it) }
                        },
                    )
                }
                _state.update { it.copy(lspConfigs = lspConfigsFromJson(obj.optJSONObject("lspConfigs"))).withinLimits() }
                restoredTerminalCount = obj.optInt("terminalTabCount", 1)
                restoredActiveTerminalIndex = obj.optInt("activeTerminalIndex", 0)

                // Without Debian (a fresh install restored from Auto Backup, or a reinstall
                // that was interrupted), the starter file is offered again once it is set
                // up. The tabs stay: one whose text survived (session/) is the user's
                // unsaved work, and dropping it here deleted that text on the next save. A
                // backup restore brings no tab text (session/ is not backed up), so those
                // tabs were already skipped above.
                if (!linuxManager.isInstalled()) prefs.edit { putBoolean(STARTER_OPENED_KEY, false) }
                if (restoredTabs.isEmpty()) {
                    val initialTab = _state.value.tabs.firstOrNull()
                    val initialValue = TextFieldValue(initialTab?.content ?: "")
                    _state.update { it.copy(activeTabId = initialTab?.id, activeTextFieldValue = initialValue) }
                    initialTab?.let { textFieldValues[it.id] = initialValue }
                }
            } catch (_: Exception) {
                initDefaultState()
            }
        } else {
            initDefaultState()
        }
    }

    /**
     * Recovery after the last run crashed or froze (see [CrashGuard]): instead of
     * reloading what broke it — and leaving "clear storage", which also wipes the Debian
     * install, as the only way out — drop it step by step. The saved state is backed up
     * first and unsaved tabs are written to files, so no code is lost.
     */
    fun applyPendingRecovery() {
        val bySafeStart = CrashGuard.safeStartOnly
        val level = CrashGuard.takeRecoveryLevel()
        if (level <= 0) return
        // Back up only on the first failure of a series: later levels would save state already reset.
        if (level == 1) prefs.getString("ui_state", null)?.let { CrashGuard.saveBackup("ui_state_backup.json", it) }
        val recovered = writeUnsavedTabsForRecovery()
        val old = _state.value
        textFieldValues.clear()
        histories.clear()
        _state.value = when {
            level == 1 -> old.copy(tabs = emptyList(), activeTabId = null, activeTextFieldValue = TextFieldValue())
            // Interface defaults, but keep the compilers, languages, LSP and build setup.
            level == 2 -> EditorUiState(
                appLanguage = old.appLanguage,
                defaultProjectDir = old.defaultProjectDir,
                languageFlags = old.languageFlags,
                languageToolConfigs = old.languageToolConfigs,
                customLanguages = old.customLanguages,
                lspConfigs = old.lspConfigs,
                buildGroups = old.buildGroups,
                languageTemplates = old.languageTemplates,
                blockDestructiveCommands = old.blockDestructiveCommands,
                isScreenKeyboardLocked = old.isScreenKeyboardLocked,
            )
            else -> EditorUiState(appLanguage = old.appLanguage)
        }.copy(
            terminalTabs = old.terminalTabs,
            activeTerminalId = old.activeTerminalId,
            recoveryLevel = level,
            recoveredDir = recovered,
            recoveryBySafeStart = bySafeStart,
        )
        if (level >= 2) restoredTerminalCount = 1
        persistState()
        if (linuxManager.isPackagesInstalled()) openStarterIfNeeded()
    }

    /**
     * Writes tabs with unsaved changes to <project>/recovered; returns that proot path, or
     * null. Also while Debian is missing: the project folder is kept across a (re)install.
     * Each copy is written like a save (the file's tabs and encoding), so a recovered
     * Makefile still runs.
     */
    private fun writeUnsavedTabsForRecovery(): String? {
        val unsaved = _state.value.tabs.filter { it.isModified || it.filePath == null }
        if (unsaved.isEmpty()) return null
        val dirProot = _state.value.defaultProjectDir.trimEnd('/') + "/recovered"
        val dir = File(linuxManager.rootfsDir, dirProot.removePrefix("/"))
        return try {
            dir.mkdirs()
            unsaved.forEach { tab ->
                val name = tab.fileName.substringAfterLast('/')
                var target = File(dir, name)
                var n = 1
                while (java.nio.file.Files.exists(target.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    target = File(dir, name.substringBeforeLast('.', name) + "-$n" +
                        name.substringAfterLast('.', "").let { if (it.isEmpty() || it == name) "" else ".$it" })
                    n++
                }
                TextCodec.write(target, diskText(tab, textFieldValues[tab.id]?.text ?: tab.content), tab.charset)
            }
            dirProot
        } catch (_: Exception) { null }
    }

    fun dismissRecoveryNotice() {
        _state.update { it.copy(recoveryLevel = 0, recoveredDir = null, recoveryBySafeStart = false) }
    }

    /** The recovery notice offers only the report of the failure it recovered from. */
    fun hasFreshDiagnosticReport(): Boolean = CrashGuard.freshReport?.exists() == true

    fun sendFreshDiagnosticReport() { CrashGuard.freshReport?.let(::sendDiagnosticReport) }

    /** About offers the newest saved report, for a user who dismissed the notice. */
    fun hasDiagnosticReport(): Boolean = CrashGuard.latestReport() != null

    fun sendLatestDiagnosticReport() { CrashGuard.latestReport()?.let(::sendDiagnosticReport) }

    private fun sendDiagnosticReport(report: File) {
        val text = try { report.readText() } catch (_: Exception) { return }
        val app = getApplication<Application>()
        val version = try { app.packageManager.getPackageInfo(app.packageName, 0).versionName } catch (_: Exception) { "?" }
        val kind = if (report.name.startsWith("hang")) "Freeze" else "Crash"
        // Fixed English subject with a tag, so reports are easy to filter in the inbox.
        val subject = "[Slayer Editor] $kind report – v$version – " +
            "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}, Android ${android.os.Build.VERSION.RELEASE}"
        val email = Intent(Intent.ACTION_SENDTO, "mailto:".toUri()).apply {
            putExtra(Intent.EXTRA_EMAIL, arrayOf(REPORT_EMAIL))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            app.startActivity(email)
        } catch (_: android.content.ActivityNotFoundException) {
            // No email app: any app that takes text (chat, notes, Drive) still works.
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_EMAIL, arrayOf(REPORT_EMAIL))
                putExtra(Intent.EXTRA_SUBJECT, subject)
                putExtra(Intent.EXTRA_TEXT, "To: $REPORT_EMAIL\n\n$text")
            }
            app.startActivity(Intent.createChooser(send, strings.get(R.string.recovery_share_report)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Shape of what was open, for crash/freeze reports. Never includes file contents. */
    private fun diagnosticSummary(): String {
        val s = _state.value
        val active = s.tabs.find { it.id == s.activeTabId }
        val text = s.activeTextFieldValue.text
        var lines = 1
        var longest = 0
        var cur = 0
        for (c in text) if (c == '\n') { lines++; longest = maxOf(longest, cur); cur = 0 } else cur++
        longest = maxOf(longest, cur)
        val ext = active?.fileName?.substringAfterLast('.', "") ?: "-"
        return "Tabs: ${s.tabs.size}; active .$ext: ${text.length} chars, $lines lines, longest line $longest\n" +
            "Folding=${s.codeFoldingEnabled} wrap=${s.wordWrap} lineNumbers=${s.showLineNumbers} " +
            "LSP(${active?.language?.name})=${s.lspConfigs[active?.language?.name]?.let { true } ?: false} " +
            "dock=${s.dockPosition} keyboardLock=${s.isScreenKeyboardLocked} terminals=${s.terminalTabs.size}"
    }

    private fun migrateProjectFiles() {
        val oldDir = File(getApplication<Application>().filesDir, "projects/default")
        if (oldDir.exists() && oldDir.isDirectory) {
            val destDir = File(linuxManager.rootfsDir, "root/SlayerEditor/default")
            destDir.mkdirs()
            // Folders included, links copied as links; the old copy goes only once all of it is in.
            var all = true
            oldDir.listFiles()?.forEach { f ->
                val dest = File(destDir, f.name)
                if (!java.nio.file.Files.exists(dest.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                    if (!FileOps.copyTreeNoFollow(f, dest)) all = false
                }
            }
            if (all) FileOps.deleteTreeNoFollow(oldDir)
        }
    }

    /** Saved numbers back in the ranges the settings allow (an old or damaged save cannot break the UI). */
    private fun EditorUiState.withinLimits(): EditorUiState {
        fun Float.within(min: Float, max: Float, default: Float) = if (isNaN()) default else coerceIn(min, max)
        return copy(
            fontSize = fontSize.within(8f, 32f, 14f),
            terminalFontSize = terminalFontSize.within(8f, 32f, 12f),
            uiScale = uiScale.within(0.8f, 1.5f, 1f),
            buttonScale = buttonScale.within(0.8f, 2f, 1f),
            terminalButtonScale = terminalButtonScale.within(0.8f, 2f, 1f),
            toolbarSpacing = toolbarSpacing.within(0.4f, 1.5f, 1f),
            consoleSpacing = consoleSpacing.within(0.4f, 1.5f, 1f),
            toolbarSpacerMin = toolbarSpacerMin.within(0f, 48f, 0f),
            consoleSpacerMin = consoleSpacerMin.within(0f, 48f, 0f),
            terminalRatio = terminalRatio.within(0.1f, 0.9f, 2f / 3f),
            tabSize = tabSize.coerceIn(1, 8),
        )
    }

    private fun initDefaultState() {
        val initialTab = _state.value.tabs.firstOrNull()
        val initialValue = TextFieldValue(initialTab?.content ?: "")
        _state.update { it.copy(activeTabId = initialTab?.id, activeTextFieldValue = initialValue) }
        initialTab?.let { textFieldValues[it.id] = initialValue }
    }


    /**
     * Saves the state. Only a snapshot is taken on the calling thread; building the JSON
     * (it holds every tab's text) and writing it run on IO, so typing in a big file does
     * not stall the UI every debounce. [sync] writes right away (activity pause/stop).
     * A write never replaces a newer one that finished first.
     */
    fun persistState(sync: Boolean = false) {
        val s = _state.value
        val texts = s.tabs.associate { it.id to (textFieldValues[it.id]?.text ?: it.content) }
        val version = persistCounter.incrementAndGet()
        if (sync) writeState(s, texts, version)
        else viewModelScope.launch(Dispatchers.IO) { writeState(s, texts, version) }
    }

    private fun writeState(s: EditorUiState, texts: Map<String, String>, version: Long) {
        val obj = JSONObject().apply {
            val tabsArr = JSONArray()
            s.tabs.forEach { tab ->
                tabsArr.put(JSONObject().apply {
                    put("id", tab.id)
                    put("fileName", tab.fileName)
                    put("language", tab.language.name)
                    put("isModified", tab.isModified)
                    put("filePath", tab.filePath ?: "")
                    put("customLanguageName", tab.customLanguageName ?: "")
                    put("indentWithTabs", tab.indentWithTabs)
                    put("tabWidth", tab.tabWidth ?: 0)
                    put("charset", tab.charset ?: "")
                    put("diskVersion", tab.diskVersion ?: "")
                })
            }
            put("tabs", tabsArr)
            put("activeTabId", s.activeTabId ?: "")
            put("isDarkTheme", s.isDarkTheme)
            put("themePreset", s.themePreset.name)
            put("fontSize", s.fontSize.toDouble())
            put("fontFamily", s.fontFamily)
            put("terminalFontFamily", s.terminalFontFamily)
            put("terminalFontSize", s.terminalFontSize.toDouble())
            put("showLineNumbers", s.showLineNumbers)
            put("wordWrap", s.wordWrap)
            put("hideAssistantBar", s.hideAssistantBar)
            put("uiScale", s.uiScale.toDouble())
            put("dockPosition", s.dockPosition.name)
            put("terminalRatio", s.terminalRatio.toDouble())
            put("cursorBlinkMode", s.cursorBlinkMode.name)
            put("isScreenKeyboardLocked", s.isScreenKeyboardLocked)
            put("blockDestructiveCommands", s.blockDestructiveCommands)
            put("buttonScale", s.buttonScale.toDouble())
            put("terminalButtonScale", s.terminalButtonScale.toDouble())
            put("toolbarSpacing", s.toolbarSpacing.toDouble())
            put("consoleSpacing", s.consoleSpacing.toDouble())
            put("toolbarSpacerMin", s.toolbarSpacerMin.toDouble())
            put("consoleSpacerMin", s.consoleSpacerMin.toDouble())
            put("toolbarSpacingAuto", s.toolbarSpacingAuto)
            put("consoleSpacingAuto", s.consoleSpacingAuto)
            put("appLanguage", s.appLanguage)
            put("toolbarOrder", JSONArray().apply { s.toolbarOrder.forEach { put(it.name) } })
            put("toolbarOverflow", JSONArray().apply { s.toolbarOverflow.forEach { put(it.name) } })
            put("consoleOrder", JSONArray().apply { s.consoleOrder.forEach { put(it.name) } })
            put("consoleOverflow", JSONArray().apply { s.consoleOverflow.forEach { put(it.name) } })
            put("defaultProjectDir", s.defaultProjectDir)
            put("codeCompletionEnabled", s.codeCompletionEnabled)
            put("autoClosingPairsEnabled", s.autoClosingPairsEnabled)
            put("codeFoldingEnabled", s.codeFoldingEnabled)
            put("bracketMatchingEnabled", s.bracketMatchingEnabled)
            put("autoDetectIndent", s.autoDetectIndent)
            put("indentMode", s.indentMode)
            put("tabSize", s.tabSize)
            put("languageTemplates", JSONObject().apply {
                s.languageTemplates.forEach { (k, v) -> put(k, v) }
            })
            put("buildGroups", JSONArray().apply {
                s.buildGroups.forEach { g ->
                    put(JSONObject().apply {
                        put("name", g.name)
                        put("files", JSONArray().apply { g.files.forEach { put(it) } })
                    })
                }
            })
            put("autoFormatOnSave", s.autoFormatOnSave)
            put("lspSuggestDismissed", JSONArray().apply { s.lspSuggestDismissed.forEach { put(it) } })
            put("recentFiles", JSONArray().apply { s.recentFiles.forEach { put(it) } })
            put("lspConfigs", lspConfigsToJson(s.lspConfigs))
            put("terminalTabCount", s.terminalTabs.size.coerceAtLeast(1))
            put("activeTerminalIndex", s.terminalTabs.indexOf(s.activeTerminalId).coerceAtLeast(0))

            put("languageFlags", languageFlagsToJson(s.languageFlags))

            put("languageToolConfigs", toolConfigsToJson(s.languageToolConfigs))

            val clArr = JSONArray()
            s.customLanguages.forEach { cl ->
                clArr.put(JSONObject().apply {
                    put("name", cl.name)
                    put("tool", cl.tool)
                    put("compiled", cl.compiled)
                    put("extension", cl.extension)
                    put("flags", cl.flags)
                })
            }
            put("customLanguages", clArr)

            val profArr = JSONArray()
            s.savedProfiles.forEach { profArr.put(it) }
            put("savedProfiles", profArr)
            put("activeProfile", s.activeProfile ?: "")
        }
        val json = obj.toString()
        synchronized(persistLock) {
            if (version < persistedVersion) return
            persistedVersion = version
            // A tab whose text could not go to session/ (full disk) keeps it in the state
            // itself, or it would be gone on the next start.
            val failed = sessionStore.save(texts)
            val out = if (failed.isEmpty()) json else {
                val arr = obj.getJSONArray("tabs")
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    texts[o.getString("id")]?.takeIf { o.getString("id") in failed }?.let { o.put("content", it) }
                }
                obj.toString()
            }
            // Most state changes (a status line, a terminal size) change nothing saved.
            if (out != lastPersistedJson) {
                prefs.edit { putString("ui_state", out) }
                lastPersistedJson = out
            }
        }
    }

    fun saveProfile(name: String) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val s = _state.value
        val profileObj = JSONObject().apply {
            put("isDarkTheme", s.isDarkTheme)
            put("themePreset", s.themePreset.name)
            put("fontSize", s.fontSize.toDouble())
            put("fontFamily", s.fontFamily)
            put("terminalFontFamily", s.terminalFontFamily)
            put("terminalFontSize", s.terminalFontSize.toDouble())
            put("showLineNumbers", s.showLineNumbers)
            put("wordWrap", s.wordWrap)
            put("hideAssistantBar", s.hideAssistantBar)
            put("uiScale", s.uiScale.toDouble())
            put("dockPosition", s.dockPosition.name)
            put("terminalRatio", s.terminalRatio.toDouble())
            put("cursorBlinkMode", s.cursorBlinkMode.name)
            put("blockDestructiveCommands", s.blockDestructiveCommands)
            put("isScreenKeyboardLocked", s.isScreenKeyboardLocked)
            put("buttonScale", s.buttonScale.toDouble())
            put("terminalButtonScale", s.terminalButtonScale.toDouble())
            put("toolbarSpacing", s.toolbarSpacing.toDouble())
            put("consoleSpacing", s.consoleSpacing.toDouble())
            put("toolbarSpacerMin", s.toolbarSpacerMin.toDouble())
            put("consoleSpacerMin", s.consoleSpacerMin.toDouble())
            put("toolbarSpacingAuto", s.toolbarSpacingAuto)
            put("consoleSpacingAuto", s.consoleSpacingAuto)
            put("appLanguage", s.appLanguage)
            put("toolbarOrder", JSONArray().apply { s.toolbarOrder.forEach { put(it.name) } })
            put("toolbarOverflow", JSONArray().apply { s.toolbarOverflow.forEach { put(it.name) } })
            put("consoleOrder", JSONArray().apply { s.consoleOrder.forEach { put(it.name) } })
            put("consoleOverflow", JSONArray().apply { s.consoleOverflow.forEach { put(it.name) } })
            put("defaultProjectDir", s.defaultProjectDir)
            put("codeCompletionEnabled", s.codeCompletionEnabled)
            put("autoClosingPairsEnabled", s.autoClosingPairsEnabled)
            put("codeFoldingEnabled", s.codeFoldingEnabled)
            put("bracketMatchingEnabled", s.bracketMatchingEnabled)
            put("autoDetectIndent", s.autoDetectIndent)
            put("indentMode", s.indentMode)
            put("tabSize", s.tabSize)
            put("languageFlags", languageFlagsToJson(s.languageFlags))
            put("languageToolConfigs", toolConfigsToJson(s.languageToolConfigs))
            put("lspConfigs", lspConfigsToJson(s.lspConfigs))
            put("autoFormatOnSave", s.autoFormatOnSave)
        }
        prefs.edit { putString("profile_$trimmed", profileObj.toString()) }
        if (trimmed !in s.savedProfiles) {
            _state.update { it.copy(savedProfiles = it.savedProfiles + trimmed, activeProfile = trimmed) }
        } else {
            _state.update { it.copy(activeProfile = trimmed) }
        }
        persistState()
    }

    fun loadProfile(name: String) {
        val json = prefs.getString("profile_$name", null) ?: return
        val languageBefore = _state.value.appLanguage
        try {
            val obj = JSONObject(json)
            val flags = languageFlagsFromJson(obj.optJSONObject("languageFlags")) ?: _state.value.languageFlags
            val toolConfigs2 = toolConfigsFromJson(obj.optJSONObject("languageToolConfigs"))

            _state.update {
                it.copy(
                    isDarkTheme = obj.optBoolean("isDarkTheme", it.isDarkTheme),
                    themePreset = try { ThemePreset.valueOf(obj.getString("themePreset")) } catch (_: Exception) { it.themePreset },
                    fontSize = obj.optDouble("fontSize", it.fontSize.toDouble()).toFloat(),
                    fontFamily = obj.optString("fontFamily", it.fontFamily),
                    terminalFontFamily = obj.optString("terminalFontFamily", it.terminalFontFamily),
                    terminalFontSize = obj.optDouble("terminalFontSize", it.terminalFontSize.toDouble()).toFloat(),
                    showLineNumbers = obj.optBoolean("showLineNumbers", it.showLineNumbers),
                    wordWrap = obj.optBoolean("wordWrap", it.wordWrap),
                    hideAssistantBar = obj.optBoolean("hideAssistantBar", it.hideAssistantBar),
                    uiScale = obj.optDouble("uiScale", it.uiScale.toDouble()).toFloat(),
                    dockPosition = try { DockPosition.valueOf(obj.getString("dockPosition")) } catch (_: Exception) { it.dockPosition },
                    terminalRatio = obj.optDouble("terminalRatio", it.terminalRatio.toDouble()).toFloat(),
                    cursorBlinkMode = try { CursorBlinkMode.valueOf(obj.getString("cursorBlinkMode")) } catch (_: Exception) { it.cursorBlinkMode },
                    blockDestructiveCommands = obj.optBoolean("blockDestructiveCommands", it.blockDestructiveCommands),
                    isScreenKeyboardLocked = obj.optBoolean("isScreenKeyboardLocked", it.isScreenKeyboardLocked),
                    buttonScale = obj.optDouble("buttonScale", it.buttonScale.toDouble()).toFloat(),
                    terminalButtonScale = obj.optDouble("terminalButtonScale", obj.optDouble("buttonScale", it.terminalButtonScale.toDouble())).toFloat(),
                    toolbarSpacing = obj.optDouble("toolbarSpacing", it.toolbarSpacing.toDouble()).toFloat(),
                    consoleSpacing = obj.optDouble("consoleSpacing", it.consoleSpacing.toDouble()).toFloat(),
                    toolbarSpacerMin = obj.optDouble("toolbarSpacerMin", it.toolbarSpacerMin.toDouble()).toFloat(),
                    consoleSpacerMin = obj.optDouble("consoleSpacerMin", it.consoleSpacerMin.toDouble()).toFloat(),
                    toolbarSpacingAuto = obj.optBoolean("toolbarSpacingAuto", it.toolbarSpacingAuto),
                    consoleSpacingAuto = obj.optBoolean("consoleSpacingAuto", it.consoleSpacingAuto),
                    appLanguage = obj.optString("appLanguage", it.appLanguage),
                    toolbarOrder = run {
                        val arr = obj.optJSONArray("toolbarOrder")
                        if (arr != null) {
                            val names = ArrayList<String>(arr.length())
                            for (i in 0 until arr.length()) names.add(arr.getString(i))
                            ToolbarItem.fromNames(names)
                        } else it.toolbarOrder
                    },
                    toolbarOverflow = run {
                        val arr = obj.optJSONArray("toolbarOverflow")
                        if (arr != null) {
                            val names = ArrayList<String>(arr.length())
                            for (i in 0 until arr.length()) names.add(arr.getString(i))
                            ToolbarItem.overflowFromNames(names) ?: it.toolbarOverflow
                        } else it.toolbarOverflow
                    },
                    consoleOrder = obj.optJSONArray("consoleOrder")?.let { a -> ConsoleItem.fromNames(jsonNames(a)) }
                        ?: it.consoleOrder,
                    consoleOverflow = obj.optJSONArray("consoleOverflow")?.let { a -> ConsoleItem.overflowFromNames(jsonNames(a)) }
                        ?: it.consoleOverflow,
                    defaultProjectDir = FileOps.projectDirOrNull(obj.optString("defaultProjectDir", it.defaultProjectDir)) ?: it.defaultProjectDir,
                    codeCompletionEnabled = obj.optBoolean("codeCompletionEnabled", it.codeCompletionEnabled),
                    autoClosingPairsEnabled = obj.optBoolean("autoClosingPairsEnabled", it.autoClosingPairsEnabled),
                    codeFoldingEnabled = obj.optBoolean("codeFoldingEnabled", it.codeFoldingEnabled),
                    bracketMatchingEnabled = obj.optBoolean("bracketMatchingEnabled", it.bracketMatchingEnabled),
                    autoDetectIndent = obj.optBoolean("autoDetectIndent", it.autoDetectIndent),
                    indentMode = obj.optString("indentMode", it.indentMode),
                    tabSize = obj.optInt("tabSize", it.tabSize),
                    languageFlags = flags,
                    languageToolConfigs = if (toolConfigs2.isNotEmpty()) toolConfigs2 else it.languageToolConfigs,
                    lspConfigs = obj.optJSONObject("lspConfigs")?.let { l -> lspConfigsFromJson(l) } ?: it.lspConfigs,
                    autoFormatOnSave = obj.optBoolean("autoFormatOnSave", it.autoFormatOnSave),
                    activeProfile = name,
                ).withinLimits()
            }
            val language = _state.value.appLanguage
            if (language != languageBefore) languageChanged(language) else persistState()
        } catch (_: Exception) {}
    }

    fun deleteProfile(name: String) {
        prefs.edit { remove("profile_$name") }
        _state.update { it.copy(savedProfiles = it.savedProfiles.filter { p -> p != name }, activeProfile = if (it.activeProfile == name) null else it.activeProfile) }
        persistState()
    }

    fun setAppLanguage(lang: String) {
        _state.update { it.copy(appLanguage = lang) }
        languageChanged(lang)
    }

    /**
     * After the app language changed (Settings, a loaded profile, Reset): it is saved as the
     * one the next start applies (MainActivity reads "app_language"), and the texts kept
     * inside Debian follow. The interface itself follows [EditorUiState.appLanguage]
     * (SlayerEditorApp applies it).
     */
    private fun languageChanged(lang: String) {
        prefs.edit { putString("app_language", lang) }
        persistState()
        // The guard's blocked-command message is baked into guard.sh; refresh it.
        viewModelScope.launch { installShellGuard() }
    }

    /**
     * One language after every start. MainActivity applies the saved "app_language" and then
     * the interface applies the one in the state: with two different ones each started the
     * activity again to undo the other, without end (a black screen that took no taps).
     * The saved one is what the user chose, also when the rest of the state cannot be read.
     */
    private fun settleAppLanguage() {
        val saved = prefs.getString("app_language", null)
        val shown = _state.value.appLanguage
        if (saved != null) _state.update { it.copy(appLanguage = saved) }
        else if (shown != "system") prefs.edit { putString("app_language", shown) }
    }

    private fun initializeLinux() {
        viewModelScope.launch {
            _state.update { it.copy(isSettingUp = true) }

            if (!linuxManager.isInstalled()) {
                appendTerminal(">>> ${strings.get(R.string.term_setting_up_debian)}\r\n")
                val success = linuxManager.setupEnvironment(listOf(_state.value.defaultProjectDir, DEFAULT_PROJECT_DIR)) { progress ->
                    appendTerminal(">>> $progress\r\n")
                    _state.update { it.copy(installStatus = progress) }
                }
                _state.update { it.copy(installStatus = null) }
                if (!success) {
                    appendTerminal(">>> ${strings.get(R.string.term_setup_failed)}\r\n")
                    _state.update { it.copy(isSettingUp = false) }
                    return@launch
                }
            } else {
                withContext(Dispatchers.IO) {
                    linuxManager.setupProot()
                    // The network may have changed since the last start: use its DNS.
                    linuxManager.writeResolvConf()
                }
            }

            installShellGuard()
            _state.update { it.copy(isSettingUp = false) }
            startShell()
        }
    }

    private suspend fun installShellGuard() = withContext(Dispatchers.IO) {
        val message = strings.get(R.string.destructive_command_blocked)
        linuxManager.installShellGuard(_state.value.blockDestructiveCommands, message)
    }

    // ── Terminal sessions (tabs) ──

    private val activeSession: TerminalManager?
        get() = terminals[_state.value.activeTerminalId]

    /** The first tab: receives setup/install messages and the compiler install. */
    private val mainSessionId: Int
        get() = _state.value.terminalTabs.firstOrNull() ?: 0

    private fun openTerminalSession(activate: Boolean): Int {
        val session = terminals.open()
        _state.update {
            it.copy(
                terminalTabs = it.terminalTabs + session.id,
                activeTerminalId = if (activate || it.activeTerminalId == 0) session.id else it.activeTerminalId,
            )
        }
        val collector = viewModelScope.launch {
            session.isRunning.collect { running ->
                _state.update { if (it.activeTerminalId == session.id) it.copy(isRunning = running) else it }
            }
        }
        runningCollectors[session.id] = collector
        return session.id
    }

    fun newTerminalTab() {
        if (_state.value.terminalTabs.size >= MAX_TERMINALS) return
        val id = openTerminalSession(activate = true)
        _state.update { it.copy(isRunning = false) }
        // During setup the shell starts together with the others in startShell().
        if (!_state.value.isSettingUp && linuxManager.isInstalled()) startShellLoop(id, shellGeneration)
    }

    fun selectTerminalTab(id: Int) {
        if (!terminals.contains(id)) return
        _state.update { it.copy(activeTerminalId = id, isRunning = terminals[id]?.isRunning?.value == true) }
    }

    fun closeTerminalTab(id: Int) {
        val tabs = _state.value.terminalTabs
        if (tabs.size <= 1 || id !in tabs) return
        shellLoops.remove(id)
        val index = tabs.indexOf(id)
        val remaining = tabs - id
        _state.update {
            val active = if (it.activeTerminalId == id) remaining[(index - 1).coerceAtLeast(0)] else it.activeTerminalId
            it.copy(terminalTabs = remaining, activeTerminalId = active, isRunning = terminals[active]?.isRunning?.value == true)
        }
        runningCollectors.remove(id)?.cancel()
        viewModelScope.launch(Dispatchers.IO) { terminals.close(id) }
    }

    private fun startShell() {
        val generation = shellGeneration
        if (!linuxManager.isPackagesInstalled()) watchCompilerInstall()
        _state.value.terminalTabs.forEach { startShellLoop(it, generation) }
    }

    private fun startShellLoop(sessionId: Int, generation: Int) {
        if (shellLoops[sessionId] == generation) return
        shellLoops[sessionId] = generation
        viewModelScope.launch {
            try {
                runShellSessions(sessionId, generation)
            } finally {
                if (shellLoops[sessionId] == generation) shellLoops.remove(sessionId)
            }
        }
    }


    /** "Installing gcc-14…" for the last package apt names in [output], or null when it names none. */
    private fun packageStatus(output: String): String? =
        InstallCatalog.packageIn(output)?.let { strings.get(R.string.install_status_package, it) }

    /** Shows the package apt is working on ("Unpacking gcc-14 ...") in the install ticker. */
    private fun followInstalledPackages() {
        installStatusJob?.cancel()
        installStatusJob = viewModelScope.launch(Dispatchers.Default) {
            terminals.events.collect { chunk ->
                val status = packageStatus(chunk.text) ?: return@collect
                _state.update { it.copy(installStatus = status) }
            }
        }
    }

    /**
     * The install notification says what the install ticker says ("Downloading: 35%",
     * "Installing gcc-14…"), for who is in another app. An install without the ticker (a
     * language server, apt typed in a terminal) gets there from its output. At most one
     * text a second: Android drops the updates of an app that sends many.
     */
    private fun followInstallsInNotification() {
        // Holds the latest text only, so the terminal never waits for the notification.
        // (merge(...).conflate() does not do that: every package waited for its second.)
        val texts = Channel<String>(Channel.CONFLATED)
        viewModelScope.launch(Dispatchers.Default) {
            launch { _state.map { it.installStatus }.distinctUntilChanged().filterNotNull().collect { texts.trySend(it) } }
            launch {
                terminals.events.collect { chunk ->
                    if (installServiceOn && _state.value.installStatus == null) packageStatus(chunk.text)?.let { texts.trySend(it) }
                }
            }
            for (text in texts) {
                InstallService.update(getApplication(), text)
                kotlinx.coroutines.delay(installNoticeMs)
            }
        }
    }

    private fun watchCompilerInstall() {
        // First run: once the shell is up, open the package picker (needs network).
        viewModelScope.launch {
            kotlinx.coroutines.delay(2000)
            val main = terminals[mainSessionId] ?: return@launch
            if (main.isRunning.value && !linuxManager.isPackagesInstalled()) {
                if (linuxManager.isNetworkAvailable()) {
                    _state.update { it.copy(showPackageDialog = true) }
                } else {
                    appendTerminal(">>> ${strings.get(R.string.term_no_internet_compilers)}\r\n")
                }
            }
        }
    }

    /** Watches the apt markers for one install run (first run or added from Settings). */
    private fun armInstallWatchers() {
        installWatchJob?.cancel()
        installWatchJob = viewModelScope.launch(Dispatchers.IO) {
            // Keep a small rolling tail: the marker may arrive split across chunks.
            val tail = StringBuilder()
            terminals.events.first { chunk ->
                tail.append(chunk.text)
                if (tail.length > 512) tail.delete(0, tail.length - 512)
                tail.contains(LinuxEnvironmentManager.PACKAGES_MARKER)
            }
            // No extra line: the install script's Tux already says it, in the app's language.
            linuxManager.markPackagesInstalled()
        }
        // Printed after apt finishes, even on failure: re-enables Stop either way.
        // Kept in a field so a new install run replaces it instead of adding another.
        installDoneJob?.cancel()
        installDoneJob = viewModelScope.launch(Dispatchers.IO) {
            val tail = StringBuilder()
            terminals.events.first { chunk ->
                tail.append(chunk.text)
                if (tail.length > 512) tail.delete(0, tail.length - 512)
                tail.contains(LinuxEnvironmentManager.PACKAGES_DONE_MARKER)
            }
            installStatusJob?.cancel()
            _state.update { it.copy(isInstallingCompilers = false, installStatus = null) }
            // Install finished: surface the languages that just got installed (clang→.ll, Rust, Go…).
            runDetection()
            // Open a starter file now that there are installed languages to offer.
            withContext(Dispatchers.Main) { openStarterIfNeeded() }
        }
    }

    /** Catalog ids whose tool is already installed (their probe is on PATH). */
    fun installedPackageIds(): Set<String> =
        InstallCatalog.options.filter { opt ->
            // JavaScript counts as installed with either runtime (gjs or node).
            if (opt.id == "js") linuxManager.isToolInstalled("gjs") || nodeBin() != null
            else linuxManager.isToolInstalled(opt.probe)
        }.map { it.id }.toSet()

    /**
     * The languages for New File, looked up in Debian each time it opens: one installed with
     * apt since the last look is there, and one whose tool is gone is not.
     */
    suspend fun languagesForNewFile(): List<NewFileLang> = withContext(Dispatchers.IO) {
        if (linuxManager.isPackagesInstalled()) runDetection(bringBack = false)
        availableLanguages()
    }

    /**
     * Languages to offer in New File: the built-ins whose tool is actually installed,
     * plus the custom languages, except the detected ones whose tool is gone. Empty when
     * nothing is installed.
     */
    fun availableLanguages(): List<NewFileLang> {
        val out = ArrayList<NewFileLang>()
        if (linuxManager.isToolInstalled("gcc")) out.add(NewFileLang("C", "main.c", null))
        if (linuxManager.isToolInstalled("g++")) out.add(NewFileLang("C++", "main.cpp", null))
        if (linuxManager.isToolInstalled("gjs") || nodeBin() != null) out.add(NewFileLang("JavaScript", "main.js", null))
        if (linuxManager.isToolInstalled("python3")) out.add(NewFileLang("Python", "main.py", null))
        for (cl in _state.value.customLanguages) {
            if (LanguageCatalog.isMissing(cl, linuxManager::isToolAnywhere)) continue
            val ext = cl.extension.ifEmpty { cl.name.lowercase().replace("+", "p").replace("#", "sharp").take(10) }
            out.add(NewFileLang(cl.name, "main.$ext", cl.name))
        }
        return out
    }

    /**
     * On first use (or once Debian is set up again), open a starter file in the first
     * installed language. Only once: tabs the user closed stay closed on later starts.
     */
    private fun openStarterIfNeeded() {
        if (prefs.getBoolean(STARTER_OPENED_KEY, false)) return
        if (_state.value.tabs.isEmpty()) {
            val first = availableLanguages().firstOrNull() ?: return
            newTab(first.defaultName, first.customName)
        }
        prefs.edit { putBoolean(STARTER_OPENED_KEY, true) }
    }

    /** Opens the package picker from Settings, to install more languages later. */
    fun openPackageManager() {
        if (_state.value.isSettingUp || _state.value.isInstallingCompilers) return
        _state.update { it.copy(showPackageDialog = true) }
    }

    fun dismissPackageDialog() { _state.update { it.copy(showPackageDialog = false) } }

    /** Package names the user typed by hand, reduced to safe tokens (no shell metachars). */
    private fun sanitizeManual(text: String): List<String> =
        text.split(Regex("\\s+")).map { it.trim() }
            .filter { it.matches(Regex("[A-Za-z0-9][A-Za-z0-9.+:-]*")) }

    /** User confirmed the package selection: install the chosen set in the main terminal. */
    fun confirmPackageInstall(selectedIds: Set<String>, rustFull: Boolean, jsNode: Boolean, manualText: String) {
        _state.update { it.copy(showPackageDialog = false) }
        val packages = InstallCatalog.packagesFor(selectedIds, rustFull, jsNode)
        val manual = sanitizeManual(manualText)
        if (packages.isEmpty() && manual.isEmpty()) { linuxManager.markPackagesInstalled(); return }
        viewModelScope.launch(Dispatchers.IO) {
            val main = terminals[mainSessionId] ?: return@launch
            if (!linuxManager.isNetworkAvailable()) {
                appendTerminal(">>> ${strings.get(R.string.term_no_internet_compilers)}\r\n")
                return@launch
            }
            // Typed into a running program the command would be its input, and the install
            // would wait forever for markers that never come.
            if (!shellIsInForeground(main)) {
                showToast(strings.get(R.string.terminal_busy))
                return@launch
            }
            appendTerminal(">>> ${strings.get(R.string.term_installing_compilers)}\r\n")
            _state.update {
                it.copy(isInstallingCompilers = true, installStatus = strings.get(R.string.install_msg_compilers))
            }
            followInstalledPackages()
            armInstallWatchers()
            val messages = mapOf(
                "MSG_WAIT" to R.string.install_msg_wait,
                "MSG_UPDATE" to R.string.install_msg_update,
                "MSG_WELCOME" to R.string.install_msg_welcome,
                "MSG_COMPILERS" to R.string.install_msg_compilers,
                "MSG_DONE" to R.string.install_msg_done,
                "MSG_FAILED" to R.string.install_msg_failed,
            ).mapValues { strings.get(it.value) }
            // Its files go to Debian's /etc: on a full disk there is no install to run.
            val command = try { linuxManager.getInstallPackagesCommand(messages, packages, manual) } catch (e: java.io.IOException) {
                installWatchJob?.cancel()
                installDoneJob?.cancel()
                installStatusJob?.cancel()
                _state.update { it.copy(isInstallingCompilers = false, installStatus = null) }
                appendTerminal(">>> ${strings.get(R.string.term_error_generic, e.message ?: e.javaClass.simpleName)}\r\n")
                return@launch
            }
            main.write(CLEAR_LINE + command + "\n")
        }
    }

    /**
     * Runs the proot shell of one tab. When the user exits it, an extra tab closes;
     * the last remaining tab restarts its shell instead. Falls back to the Android
     * shell only if proot dies right after starting (i.e. it is broken).
     */
    private suspend fun runShellSessions(sessionId: Int, generation: Int) {
        val shellCmd = linuxManager.getShellCommand()
        val env = linuxManager.getEnvironment()
        while (generation == shellGeneration) {
            val session = terminals[sessionId] ?: return
            val startedAt = android.os.SystemClock.elapsedRealtime()
            session.startShell(shellCmd[0], shellCmd.drop(1).toTypedArray(), env)
            if (generation != shellGeneration || !terminals.contains(sessionId)) return
            if (android.os.SystemClock.elapsedRealtime() - startedAt < 3000) {
                appendTerminal(">>> ${strings.get(R.string.term_proot_failed_fallback)}\r\n", sessionId)
                val appHome = getApplication<Application>().filesDir.absolutePath
                session.startShell(
                    "/system/bin/sh",
                    arrayOf("-c", "cd $appHome && exec /system/bin/sh -l"),
                    mapOf("TERM" to "xterm-256color", "HOME" to appHome)
                )
                return
            }
            if (_state.value.terminalTabs.size > 1) {
                closeTerminalTab(sessionId)
                return
            }
            appendTerminal("\r\n>>> ${strings.get(R.string.term_session_ended)}\r\n", sessionId)
        }
    }

    private fun appendTerminal(text: String, sessionId: Int = mainSessionId) {
        terminals.append(sessionId, text)
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\\''") + "'"

    /** The terminal shows the shell's prompt (no program in the foreground): safe to type a command. */
    private fun shellIsInForeground(session: TerminalManager): Boolean = session.shellAtPrompt()

    /** Proot path ("/root/...") of a host file inside the rootfs, or null if outside it. */
    private fun prootPathOf(f: File): String? {
        val root = linuxManager.rootfsDir.absoluteFile.normalize()
        val file = f.absoluteFile.normalize()
        if (!file.path.startsWith(root.path + File.separator)) return null
        return "/" + file.relativeTo(root).path
    }

    /** The tab showing [f], matched by full path (not just by name). */
    private fun tabForFile(f: File): EditorTab? {
        val path = prootPathOf(f)
        return _state.value.tabs.find { tab ->
            if (tab.filePath != null) tab.filePath == path
            else tab.fileName == f.name && f.absoluteFile.parentFile == projectDir.absoluteFile
        }
    }

    /**
     * The host file for a proot path. Debian's own absolute links ("/usr/bin/x" pointing
     * at "/etc/alternatives/x") are followed inside the rootfs, the way the shell sees
     * them, not on Android's root. Null when the path would leave Debian.
     */
    private fun hostFileOf(prootPath: String): File? {
        val root = linuxManager.rootfsDir.absoluteFile.normalize()
        var f = File(root, prootPath.removePrefix("/")).normalize()
        var hops = 0
        while (hops++ < 40 && java.nio.file.Files.isSymbolicLink(f.toPath())) {
            val target = try { java.nio.file.Files.readSymbolicLink(f.toPath()).toString() } catch (_: Exception) { break }
            f = (if (target.startsWith("/")) File(root, target.removePrefix("/")) else File(f.parentFile, target)).normalize()
        }
        return f.takeIf { isInsideRootfs(it) }
    }

    /** [f] is inside the Debian rootfs, also once the links in its folders are resolved. */
    private fun isInsideRootfs(f: File): Boolean {
        val root = linuxManager.rootfsDir.absoluteFile.normalize()
        val n = f.absoluteFile.normalize()
        if (!n.path.startsWith(root.path + File.separator)) return false
        val existing = generateSequence(n.parentFile) { it.parentFile }.firstOrNull { it.exists() } ?: return false
        val canonRoot = root.canonicalPath
        return existing.canonicalPath.let { it == canonRoot || it.startsWith(canonRoot + File.separator) }
    }

    private fun isModifiedText(tabId: String, text: String): Boolean = savedTexts[tabId]?.let { it != text } ?: true

    /**
     * [writeTabToDisk], unless something else changed the file since the tab last read or
     * wrote it: that change is never overwritten without asking. A tab without edits shows
     * the file instead (its path is returned: Run goes on with what the file holds); one
     * with edits asks which text stays, and [action] goes on after the answer. A failure
     * (read-only file, full disk...) is reported instead of crashing. Null: not saved.
     * The text is read here, not by the caller: the tab may be reloaded while this waits.
     */
    private suspend fun saveTab(tabId: String, action: SaveAction): String? = diskMutex.withLock {
        val name = _state.value.tabs.find { it.id == tabId }?.fileName.orEmpty()
        try {
            when (val sync = syncWithFile(tabId)) {
                DiskSync.Same -> writeTabToDisk(tabId)
                DiskSync.Reloaded -> {
                    showToast(strings.get(R.string.disk_reloaded, name))
                    _state.value.tabs.find { it.id == tabId }?.filePath
                }
                is DiskSync.Conflict -> {
                    _state.update { it.copy(diskConflict = DiskConflict(tabId, name, action, sync.seen)) }
                    null
                }
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            showToast(strings.get(R.string.save_failed, name) + (e.message?.let { "\n$it" } ?: ""))
            null
        }
    }

    private sealed interface DiskSync {
        /** Nothing else wrote the file (or there is none yet). */
        data object Same : DiskSync
        /** It changed, and the tab, which had no edits, now shows it. */
        data object Reloaded : DiskSync
        /** It changed to [seen], and the tab has edits (or cannot show it: huge, binary). */
        class Conflict(val seen: String) : DiskSync
    }

    /** Compares [tabId]'s file with what the tab last read or wrote. Call it with [diskMutex] held, on IO. */
    private suspend fun syncWithFile(tabId: String): DiskSync {
        val tab = _state.value.tabs.find { it.id == tabId } ?: return DiskSync.Same
        // Never saved, or deleted: saving creates it.
        val file = tab.filePath?.let(::hostFileOf)?.takeIf { it.isFile } ?: return DiskSync.Same
        if (tab.diskVersion != null && FileVersion.matches(file, tab.diskVersion)) return DiskSync.Same
        val loaded = loadForEditing(file)
        // Not readable: what it holds is unknown, so nothing is written over it.
        if (loaded is Loaded.Failed) throw java.io.IOException(loaded.message)
        if (loaded is Loaded.Text) {
            // The text of the tab (a session that did not keep the version, the same edit made
            // twice, or only the indentation changed, by gofmt): nothing to show, but a save
            // must write it the way the file has it now.
            val text = textFieldValues[tabId]?.text ?: tab.content
            val shown = indented(loaded.content, tab)
            if (shown.content == text || loaded.content == text) {
                savedTexts[tabId] = text
                diskOriginals[tabId] = loaded.content
                val same = shown.content == text
                _state.update { s ->
                    s.copy(tabs = s.tabs.map {
                        if (it.id == tabId) it.copy(
                            isModified = isModifiedText(tabId, textFieldValues[tabId]?.text ?: it.content),
                            indentWithTabs = if (same) shown.useTabs else it.indentWithTabs,
                            tabWidth = if (same) shown.width else it.tabWidth,
                            charset = loaded.charset, diskVersion = loaded.version,
                        ) else it
                    })
                }
                return DiskSync.Same
            }
        }
        // A session from before 5.0.0 cannot tell who changed the file: as it always did, the edits win.
        if (tab.diskVersion == null && tab.isModified) return DiskSync.Same
        val seen = (loaded as? Loaded.Text)?.version ?: FileVersion.of(file)
        return withContext(Dispatchers.Main) {
            val now = _state.value.tabs.find { it.id == tabId } ?: return@withContext DiskSync.Same // closed meanwhile
            if (now.isModified || loaded !is Loaded.Text) return@withContext DiskSync.Conflict(seen)
            showFile(now, loaded)
            DiskSync.Reloaded
        }
    }

    private fun setDiskVersion(tabId: String, version: String) {
        _state.update { s -> s.copy(tabs = s.tabs.map { if (it.id == tabId) it.copy(diskVersion = version) else it }) }
    }

    /** Shows in [tab] what its file holds now, as one undo step. Main thread. */
    private fun showFile(tab: EditorTab, loaded: Loaded.Text) {
        val shown = indented(loaded.content, tab)
        replaceText(tab.id, shown.content, loaded.content) {
            it.copy(indentWithTabs = shown.useTabs, tabWidth = shown.width, charset = loaded.charset, diskVersion = loaded.version)
        }
    }

    /**
     * Replaces the text of a tab with [content], which its file holds as [raw]: one undo
     * step, like any edit, with the caret kept in place. Main thread.
     */
    private fun replaceText(tabId: String, content: String, raw: String, change: (EditorTab) -> EditorTab = { it }) {
        val s0 = _state.value
        val before = (if (s0.activeTabId == tabId) s0.activeTextFieldValue else textFieldValues[tabId])
            ?: TextFieldValue(s0.tabs.find { it.id == tabId }?.content ?: return)
        val history = historyOf(tabId)
        history.record(com.slayereditor.app.ui.editor.UndoHistory.Entry(before.text, before.selection.start, before.selection.end), content)
        val value = TextFieldValue(content, TextRange(before.selection.start.coerceAtMost(content.length), before.selection.end.coerceAtMost(content.length)))
        textFieldValues[tabId] = value
        savedTexts[tabId] = content
        diskOriginals[tabId] = raw
        // Only that tab changes, even if another one is shown now.
        _state.update { s ->
            val active = s.activeTabId == tabId
            s.copy(
                activeTextFieldValue = if (active) value else s.activeTextFieldValue,
                canUndo = if (active) history.canUndo else s.canUndo,
                canRedo = if (active) history.canRedo else s.canRedo,
                tabs = s.tabs.map { if (it.id == tabId) change(it).copy(content = content, isModified = false) else it },
            )
        }
    }

    private fun checkOpenFiles() {
        viewModelScope.launch(Dispatchers.IO) { followOpenFiles() }
    }

    /**
     * The tabs without edits show what their files hold now. A tab with edits is left
     * alone: the user is asked when saving it, not while typing.
     */
    private suspend fun followOpenFiles() = withContext(Dispatchers.IO) {
        val reloaded = _state.value.tabs.filter { tab ->
            if (tab.isModified) return@filter false
            val file = tab.filePath?.let(::hostFileOf)?.takeIf { it.isFile } ?: return@filter false
            val stamp = "${file.path}:${file.length()}:" + runCatching { java.nio.file.Files.getLastModifiedTime(file.toPath()) }.getOrNull()
            if (diskStamps[tab.id] == stamp) return@filter false
            val sync = runCatching { diskMutex.withLock { syncWithFile(tab.id) } }
                .onFailure { if (it is kotlinx.coroutines.CancellationException) throw it }.getOrNull()
            if (sync != null) diskStamps[tab.id] = stamp
            sync == DiskSync.Reloaded
        }
        if (reloaded.isNotEmpty()) showToast(strings.get(R.string.disk_reloaded, reloaded.joinToString(", ") { it.fileName }))
    }

    fun dismissDiskConflict() {
        _state.update { it.copy(diskConflict = null) }
    }

    /** The tab's text stays: it replaces what the file has now, and what the user asked for goes on. */
    fun keepTabText() {
        val conflict = _state.value.diskConflict ?: return
        dismissDiskConflict()
        // Changed once more since the question: the save asks again.
        setDiskVersion(conflict.tabId, conflict.seen)
        if (conflict.action == SaveAction.CLOSE) { saveTabAndClose(conflict.tabId); return }
        selectTab(conflict.tabId)
        when (conflict.action) {
            SaveAction.RUN -> run()
            SaveAction.RUN_INTERACTIVE -> runInteractive()
            SaveAction.FORMAT -> formatDocument()
            else -> save()
        }
    }

    /** The file's text stays: the tab shows it, and Undo brings the tab's own text back. */
    fun loadFileText() {
        val conflict = _state.value.diskConflict ?: return
        dismissDiskConflict()
        selectTab(conflict.tabId)
        viewModelScope.launch(Dispatchers.IO) {
            diskMutex.withLock {
                val file = _state.value.tabs.find { it.id == conflict.tabId }?.filePath?.let(::hostFileOf) ?: return@withLock
                val loaded = loadForEditing(file)
                withContext(Dispatchers.Main) {
                    val tab = _state.value.tabs.find { it.id == conflict.tabId } ?: return@withContext
                    if (loaded is Loaded.Text) showFile(tab, loaded) else reportNotLoaded(loaded, tab.fileName)
                }
            }
        }
    }

    /** Writes [text] to the tab's file (its own path, or the project dir) and returns the proot path. */
    private fun writeTabToDisk(tabId: String): String? {
        val tab = _state.value.tabs.find { it.id == tabId } ?: return null
        val text = textFieldValues[tabId]?.text ?: tab.content
        var target = (if (tab.filePath != null) hostFileOf(tab.filePath)
            else File(projectDir, tab.fileName).takeIf { FileOps.isValidName(tab.fileName) && isInsideRootfs(it) })
        if (target == null) {
            showToast(strings.get(R.string.invalid_folder))
            return null
        }
        // A tab never saved has no file of its own yet: a file of the same name in the
        // project folder belongs to someone else (an older project, another new tab),
        // so it gets a free name instead of being overwritten.
        if (tab.filePath == null && java.nio.file.Files.exists(target.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            val free = FileOps.freeName(target.parentFile ?: projectDir, tab.fileName)
            showToast(strings.get(R.string.saved_as_unique, tab.fileName, free))
            target = File(target.parentFile, free)
        }
        target.parentFile?.mkdirs()
        val disk = diskText(tab, text)
        val usedCharset = TextCodec.write(target, disk, tab.charset)
        val version = FileVersion.of(TextCodec.encode(disk, usedCharset).first)
        if (usedCharset != tab.charset) showToast(strings.get(R.string.saved_as_utf8, target.name, tab.charset ?: ""))
        val savedPath = tab.filePath ?: prootPathOf(target) ?: return null
        val savedName = if (tab.filePath != null) tab.fileName else target.name
        savedTexts[tabId] = text
        diskOriginals[tabId] = disk
        _state.update { s ->
            s.copy(
                tabs = s.tabs.map {
                    // Typed while this was writing: the tab still has unsaved changes.
                    val unchanged = (textFieldValues[it.id]?.text ?: it.content) == text
                    if (it.id == tabId) it.copy(
                        isModified = it.isModified && !unchanged, filePath = savedPath, fileName = savedName, charset = usedCharset,
                        diskVersion = version,
                    ) else it
                },
                saveCount = s.saveCount + 1,
            )
        }
        return savedPath
    }

    /** Indent width used for [tab]: its own (detected on open) or the global setting. */
    private fun widthOf(tab: EditorTab): Int = tab.tabWidth ?: _state.value.tabSize

    /**
     * What goes to disk: the editor shows spaces; a tab-indented file gets its tabs back.
     * Lines the user did not touch keep their own indentation, compared with the file as
     * it was opened or last saved; after a restart that is read from the disk, which still
     * holds the last saved version.
     */
    private fun diskText(tab: EditorTab, text: String): String {
        if (!tab.indentWithTabs) return text
        val original = diskOriginals[tab.id] ?: diskTextOf(tab)?.also { diskOriginals[tab.id] = it }
        return Indentation.retabLeading(text, widthOf(tab), original)
    }

    /** The text of [tab]'s file as it is on disk now (in the file's own encoding), or null. */
    private fun diskTextOf(tab: EditorTab): String? {
        val file = tab.filePath?.let(::hostFileOf) ?: return null
        return try {
            if (!file.isFile || file.length() > MAX_OPEN_BYTES) return null
            val bytes = file.readBytes()
            tab.charset?.let { cs -> runCatching { String(bytes, charset(cs)) }.getOrNull() } ?: TextCodec.decode(bytes).first
        } catch (_: Exception) { null }
    }

    /** Saves [tabId] (whether or not it is the active tab) and then closes it. */
    fun saveTabAndClose(tabId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = saveTab(tabId, SaveAction.CLOSE) != null
            withContext(Dispatchers.Main) { if (ok) closeTab(tabId) }
        }
    }

    private fun toolAndFlags(lang: Language, st: EditorUiState): Triple<String, String, Boolean> {
        val defaults = LanguageDefaults.configFor(lang)
        val cfg = st.languageToolConfigs[lang.name]
        val tool = cfg?.tool?.takeIf { it.isNotBlank() } ?: defaults.tool
        val flags = cfg?.flags ?: defaults.flags
        val execute = cfg?.execute ?: true
        return Triple(tool, flags, execute)
    }

    /** Names of files in [dirPath] (a proot path) whose extension equals [ext]. */
    private fun sourceFileNames(dirPath: String, ext: String): List<String> {
        val real = File(linuxManager.rootfsDir, dirPath.removePrefix("/"))
        return real.listFiles()
            ?.filter { it.isFile }
            ?.map { it.name }
            ?.filter { it.substringAfterLast('.', "").equals(ext, ignoreCase = true) }
            ?.sorted() ?: emptyList()
    }

    /**
     * Kotlin needs its own run commands (compile to a jar for Run, a script for the
     * interactive button), so it is handled apart from the generic custom-language path.
     */
    private fun isKotlin(cl: CustomLanguage): Boolean =
        cl.name.equals("Kotlin", ignoreCase = true) ||
            cl.runTool.equals("kotlin", ignoreCase = true) ||
            cl.extension.equals("kt", ignoreCase = true) ||
            cl.extension.equals("kts", ignoreCase = true)

    /** The Node binary that exists (Debian ships it as "node" or "nodejs"), or null. */
    private fun nodeBin(): String? = when {
        linuxManager.isToolInstalled("node") -> "node"
        linuxManager.isToolInstalled("nodejs") -> "nodejs"
        else -> null
    }

    /**
     * The interactive-run command for a custom language: a REPL/shell of that language.
     * Python/JS are handled apart (they are built in). Kotlin and compiled tools have no
     * REPL (null). Lua runs the file first and keeps its state; the others open a bare REPL.
     */
    private fun interactiveCommandFor(cl: CustomLanguage, dir: String, file: String, ext: String): String? {
        // A Kotlin script (.kts) opens the Kotlin REPL (type `:load <file>` there to run
        // it and keep its state); a Kotlin program (.kt) is compiled, so no REPL.
        if (isKotlin(cl)) return if (ext == "kts") "cd $dir && kotlinc" else null
        val t = cl.runTool.lowercase()
        val n = cl.name.lowercase()
        return when {
            // Compile-and-run tools have no REPL, so interactive does nothing (like C/C++).
            t == "go" || t == "go run" || n == "go" || t == "java" || n == "java" ||
                t == "perl" || n == "perl" -> null
            t == "ruby" || n == "ruby" -> "cd $dir && irb"
            t == "lua" || t == "luajit" || n == "lua" -> "cd $dir && lua -i $file"
            t == "php" || n == "php" -> "cd $dir && php -a"
            t == "rscript" || n == "r" -> "cd $dir && R"
            t == "node" || t == "nodejs" -> "cd $dir && node"
            cl.compiled -> null
            else -> null
        }
    }

    /** True when [fileName] in [dirPath] defines a program entry point (`main`). */
    private fun definesEntryPoint(dirPath: String, fileName: String, ext: String): Boolean {
        val text = try {
            File(File(linuxManager.rootfsDir, dirPath.removePrefix("/")), fileName).readText()
        } catch (_: Exception) { return false }
        // Strings first ("/*" or "//" inside one is no comment), then comments.
        val code = text
            .replace(Regex(""""(?:\\.|[^"\\\n])*+"|'(?:\\.|[^'\\\n])*+'"""), "\"\"")
            .replace(Regex("""/\*[\s\S]*?\*/"""), "")
            .replace(Regex("""(?m)//.*$"""), "")
        return when (ext.lowercase()) {
            "go" -> GO_MAIN.containsMatchIn(code)
            else -> C_MAIN.containsMatchIn(code)
        }
    }

    // ── Build groups (named sets of full file paths, compiled together) ──

    /** Creates or replaces a group by name; its files are removed from other groups. */
    fun saveBuildGroup(name: String, files: List<String>) {
        val trimmed = name.trim()
        val paths = files.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        if (trimmed.isEmpty() || paths.isEmpty()) return
        _state.update { s ->
            val kept = s.buildGroups
                .map { g -> if (g.name != trimmed) g.copy(files = g.files - paths.toSet()) else g }
                .filterNot { it.name != trimmed && it.files.isEmpty() }
                .filterNot { it.name == trimmed }
            s.copy(buildGroups = kept + BuildGroup(trimmed, paths))
        }
        persistState()
    }

    fun deleteBuildGroup(name: String) {
        _state.update { it.copy(buildGroups = it.buildGroups.filterNot { g -> g.name == name }) }
        persistState()
    }

    /** Creates a folder [name] inside [parentProot] (a proot dir path); true on success. */
    fun createFolder(parentProot: String, name: String): Boolean {
        val clean = name.trim().trim('/')
        // Nested folders ("a/b") are fine; "." and ".." segments would leave the parent.
        if (clean.isEmpty() || clean.split('/').any { !FileOps.isValidName(it) }) {
            showToast(strings.get(R.string.invalid_file_name))
            return false
        }
        val dir = File(File(linuxManager.rootfsDir, parentProot.removePrefix("/")), clean)
        val ok = dir.exists() || dir.mkdirs()
        if (ok) _state.update { it.copy(saveCount = it.saveCount + 1) }
        return ok
    }

    private fun addRecentFile(prootPath: String) {
        _state.update { s ->
            s.copy(recentFiles = (listOf(prootPath) + s.recentFiles.filter { it != prootPath }).take(15))
        }
    }

    fun clearRecentFiles() {
        _state.update { it.copy(recentFiles = emptyList()) }
        persistState()
    }

    fun run() {
        val st = _state.value
        val activeTab = st.tabs.find { it.id == st.activeTabId } ?: return

        viewModelScope.launch(Dispatchers.IO) {
            if (_state.value.isInteractiveMode) {
                val s0 = activeSession
                val q0 = _state.value.interactiveQuit
                s0?.write("\u0003")
                kotlinx.coroutines.delay(150)
                if (q0 != null) s0?.write("$q0\n") else s0?.write("\u0004")
                _state.update { it.copy(isInteractiveMode = false, interactiveQuit = null) }
                kotlinx.coroutines.withTimeoutOrNull(5000) {
                    terminals.events.first { it.text.contains("@SlayerEditor") }
                }
                kotlinx.coroutines.delay(150)
            }

            val path = saveTab(activeTab.id, SaveAction.RUN) ?: return@launch
            val dirPath = path.substringBeforeLast('/').ifEmpty { "/" }
            val dir = shellQuote(dirPath)
            val file = shellQuote(path.substringAfterLast('/'))
            val fileExt = activeTab.fileName.substringAfterLast('.', "").lowercase()
            val isHeader = fileExt in RunSources.HEADER_EXTS
            // Headers are only #included, so a group never compiles them; a group left
            // with no source files counts as no group.
            val group = st.buildGroups.firstOrNull { path in it.files }?.files
                ?.filterNot(RunSources::isHeader)?.takeIf { it.isNotEmpty() }
            // Run from a header compiles the sources it belongs to (its group, or the C/C++ files beside it).
            val ext = if (!isHeader) fileExt else RunSources.sourceExtForHeader(
                fileExt,
                group ?: (sourceFileNames(dirPath, "c") + sourceFileNames(dirPath, "cpp")),
            )

            val customLang = activeTab.customLanguageName?.let { name ->
                st.customLanguages.find { it.name == name }
            }
            // Each terminal tab builds to its own binary, so two tabs running at once
            // do not overwrite each other's program.
            val runTab = _state.value.activeTerminalId
            val out = RunSources.outputPath(if (runTab == mainSessionId) null else runTab)
            val command = if (RunSources.isMultiFile(ext)) {
                // C/C++/Go/Java: compile the group that holds this file (full paths,
                // possibly across folders), else every file of the same extension here.
                val resolved = RunSources.resolveNames(sourceFileNames(dirPath, ext), group)
                // Without an explicit group, don't link two standalone programs (each
                // with its own main) that happen to share a folder. Java links nothing.
                val names = when {
                    group != null || ext == "java" -> resolved
                    // A header has no main of its own to pick, so it can only stand in for
                    // a folder that holds exactly one program.
                    isHeader -> resolved.takeIf { r -> r.count { definesEntryPoint(dirPath, it, ext) } == 1 }.orEmpty()
                    else -> RunSources.withSingleEntry(resolved, path.substringAfterLast('/')) { n ->
                        definesEntryPoint(dirPath, n, ext)
                    }
                }
                if (names.isEmpty()) {
                    appendTerminal("\r\n>>> ${strings.get(R.string.term_header_no_program, activeTab.fileName)}\r\n", _state.value.activeTerminalId)
                    return@launch
                }
                // A header builds its sources, so it takes their language's compiler and flags,
                // never a custom language the header tab itself may be tagged with.
                val (tool, flags) = if (isHeader) {
                    toolAndFlags(Language.fromExtension(ext) ?: Language.C, st).let { it.first to it.second }
                } else {
                    customLang?.let { it.runTool to it.flags } ?: toolAndFlags(activeTab.language, st).let { it.first to it.second }
                }
                RunSources.command(ext, tool, flags, dir, names.map { shellQuote(it) }, out)
            } else if (customLang != null) {
                if (isKotlin(customLang)) {
                    // .kt is a program (compile to a jar and run it); .kts is a script.
                    if (ext == "kts") "cd $dir && kotlinc -script $file"
                    else "cd $dir && kotlinc ${customLang.flags} $file -include-runtime -d $out.jar && java -jar $out.jar"
                } else if (customLang.compiled) {
                    "cd $dir && ${customLang.runTool} -o $out ${customLang.flags} $file && $out"
                } else {
                    "cd $dir && ${customLang.runTool} ${customLang.flags} $file"
                }
            } else if (activeTab.language == Language.TEXT) {
                // Plain text has no compiler; a shell script is the one kind that runs.
                if (fileExt == "sh" || fileExt == "bash") "cd $dir && bash $file"
                else {
                    showToast(strings.get(R.string.run_no_runner, activeTab.fileName))
                    return@launch
                }
            } else {
                val lang = activeTab.language
                val (tool0, flags, execute) = toolAndFlags(lang, st)
                // JavaScript: prefer Node when it is installed (it also powers the REPL).
                // TypeScript needs a runner that strips the types (Debian's Node 20 cannot).
                val typescript = lang == Language.JAVASCRIPT && fileExt in setOf("ts", "tsx", "mts", "cts")
                val tsRunner = listOf("tsx", "ts-node").firstOrNull { linuxManager.isToolInstalled(it) }
                if (typescript && tsRunner == null) {
                    showToast(strings.get(R.string.run_ts_needs_tool))
                    return@launch
                }
                val tool = when {
                    typescript -> tsRunner!!
                    lang == Language.JAVASCRIPT && tool0 == "gjs" -> nodeBin() ?: tool0
                    else -> tool0
                }
                val compiled = lang in listOf(Language.C, Language.CPP, Language.RUST)
                if (compiled && execute) {
                    "cd $dir && $tool $flags $file -o $out && $out"
                } else if (compiled) {
                    "cd $dir && $tool $flags $file -o $out"
                } else {
                    "cd $dir && $tool $flags $file"
                }
            }
            val session = activeSession ?: return@launch
            if (!shellIsInForeground(session)) {
                // A program still runs there (waiting for input, a server...): the command
                // would become its input. Stop it first, or use another terminal tab.
                showToast(strings.get(R.string.terminal_busy))
                return@launch
            }
            session.write(CLEAR_LINE + command + "\n")
            maybeRequestReview()
        }
    }


    /** Counts a Run and, when [ReviewPolicy] allows, asks for a review once the output has had time to show. */
    private fun maybeRequestReview() {
        val now = System.currentTimeMillis()
        val runs = prefs.getInt(REVIEW_RUNS_KEY, 0) + 1
        prefs.edit { putInt(REVIEW_RUNS_KEY, runs) }
        val ask = ReviewPolicy.shouldAsk(
            runs = runs,
            firstUseMs = prefs.getLong(FIRST_USE_KEY, now),
            lastAskMs = prefs.getLong(REVIEW_LAST_ASK_KEY, 0L),
            runsAtLastAsk = prefs.getInt(REVIEW_RUNS_AT_ASK_KEY, 0),
            nowMs = now,
        )
        if (!ask) return
        prefs.edit { putLong(REVIEW_LAST_ASK_KEY, now); putInt(REVIEW_RUNS_AT_ASK_KEY, runs) }
        viewModelScope.launch {
            kotlinx.coroutines.delay(8_000)
            _reviewRequests.emit(Unit)
        }
    }

    fun stop() {
        val interactive = _state.value.isInteractiveMode
        val session = activeSession ?: return
        // Run on IO, not the main dispatcher: a flooding loop (e.g. while True:
        // print) keeps the main thread busy rendering output, which would delay
        // dispatch of the Ctrl+C by a second or more. IO sends it immediately.
        viewModelScope.launch(Dispatchers.IO) {
            // Ctrl+C interrupts any running code (breaks infinite loops). In an
            // interactive REPL that only returns to the prompt, so Ctrl+D (EOF)
            // then cleanly exits it. We must NOT also send "exit()": once Ctrl+D
            // has dropped back to the shell, that text would land in bash and
            // leave it stuck at the PS2 continuation prompt.
            session.write("\u0003")
            if (interactive) {
                kotlinx.coroutines.delay(150)
                // A REPL-specific quit command (e.g. Kotlin ":quit") where Ctrl+D is
                // ignored; otherwise Ctrl+D (EOF) exits Python, Node, irb, php and R.
                val quit = _state.value.interactiveQuit
                if (quit != null) session.write("$quit\n") else session.write("\u0004")
                _state.update { it.copy(isInteractiveMode = false, interactiveQuit = null) }
            }
        }
    }

    // Destructive commands are blocked by the bash guard inside proot (see
    // slayer_guard.sh), which sees the real command line — including history
    // recall, paste and tab completion — so input is passed through as-is.
    fun onTerminalInput(sessionId: Int, text: String) {
        // Queued per session, in typing order (see TerminalManager.send).
        terminals[sessionId]?.send(text)
    }

    fun onTerminalResize(sessionId: Int, cols: Int, rows: Int) {
        terminals[sessionId]?.resize(cols, rows)
        _state.update { if (it.activeTerminalId == sessionId) it.copy(terminalCols = cols, terminalRows = rows) else it }
    }

    /**
     * The panel clears its own screen; at the prompt Ctrl+L also redraws the prompt at the
     * top. Nothing is typed while a program runs (it would get the text as input).
     */
    fun clearTerminal() {
        val session = activeSession ?: return
        viewModelScope.launch(Dispatchers.IO) { if (shellIsInForeground(session)) session.send("\u000c") }
    }

    fun onTextChange(tabId: String, value: TextFieldValue) {
        if (_state.value.activeTabId != tabId) return
        val oldTab = _state.value.tabs.find { it.id == tabId }
        val oldText = oldTab?.content ?: ""
        val oldSelection = _state.value.activeTextFieldValue.selection
        _state.update { it.copy(activeTextFieldValue = value) }
        textFieldValues[tabId] = value
        if (oldText != value.text) {
            val history = historyOf(tabId)
            history.record(com.slayereditor.app.ui.editor.UndoHistory.Entry(oldText, oldSelection.start, oldSelection.end), value.text)
            _state.update { s ->
                s.copy(
                    tabs = s.tabs.map { if (it.id == tabId) it.copy(content = value.text, isModified = isModifiedText(tabId, value.text)) else it },
                    canUndo = history.canUndo,
                    canRedo = history.canRedo,
                )
            }
        }
    }

    private fun clipboard(): ClipboardManager =
        getApplication<Application>().getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    /** Copies the selection (or the current line when nothing is selected). */
    fun copySelection() {
        val v = _state.value.activeTextFieldValue
        val (s, e) = EditOps.target(v.text, v.selection.start, v.selection.end)
        if (e <= s) return
        if (!clipboard().copyText("code", v.text.substring(s, e))) showToast(strings.get(R.string.copy_too_large))
    }

    /** Cuts the selection (or the current line) to the clipboard. */
    fun cutSelection() {
        val tabId = _state.value.activeTabId ?: return
        val v = _state.value.activeTextFieldValue
        val (s, e) = EditOps.target(v.text, v.selection.start, v.selection.end)
        if (e <= s) return
        // Not copied: nothing is cut either, or the text would be gone.
        if (!clipboard().copyText("code", v.text.substring(s, e))) { showToast(strings.get(R.string.copy_too_large)); return }
        onTextChange(tabId, v.copy(text = v.text.substring(0, s) + v.text.substring(e), selection = TextRange(s)))
    }

    /** Pastes clipboard text over the selection (or at the caret). */
    fun pasteClipboard() {
        val tabId = _state.value.activeTabId ?: return
        val clip = clipboard().primaryClip?.getItemAt(0)?.coerceToText(getApplication())?.toString()
        if (clip.isNullOrEmpty()) return
        val v = _state.value.activeTextFieldValue
        val s = minOf(v.selection.start, v.selection.end)
        val e = maxOf(v.selection.start, v.selection.end)
        onTextChange(tabId, v.copy(text = v.text.substring(0, s) + clip + v.text.substring(e), selection = TextRange(s + clip.length)))
    }

    fun selectAll() {
        val tabId = _state.value.activeTabId ?: return
        val v = _state.value.activeTextFieldValue
        onTextChange(tabId, v.copy(selection = TextRange(0, v.text.length)))
    }

    fun undo() = stepHistory(redo = false)

    fun redo() = stepHistory(redo = true)

    private fun stepHistory(redo: Boolean) {
        val tabId = _state.value.activeTabId ?: return
        val history = histories[tabId] ?: return
        val current = textFieldValues[tabId] ?: return
        val now = com.slayereditor.app.ui.editor.UndoHistory.Entry(current.text, current.selection.start, current.selection.end)
        val entry = (if (redo) history.redo(now) else history.undo(now)) ?: return
        val len = entry.text.length
        // Back where the edit was, not at the end of the file.
        val newVal = TextFieldValue(entry.text, TextRange(entry.selStart.coerceIn(0, len), entry.selEnd.coerceIn(0, len)))
        textFieldValues[tabId] = newVal
        // Keeps the tab's content in sync, so the next edit records the right text.
        _state.update { s ->
            s.copy(
                activeTextFieldValue = newVal,
                canUndo = history.canUndo,
                canRedo = history.canRedo,
                tabs = s.tabs.map { if (it.id == tabId) it.copy(content = entry.text, isModified = isModifiedText(tabId, entry.text)) else it },
            )
        }
    }

    fun selectTab(tabId: String) {
        val st = _state.value
        if (st.activeTabId == tabId) return
        st.activeTabId?.let { textFieldValues[it] = st.activeTextFieldValue }
        val targetTab = st.tabs.find { it.id == tabId }
        val targetValue = textFieldValues[tabId] ?: TextFieldValue(targetTab?.content ?: "")
        _state.update {
            it.copy(
                activeTabId = tabId,
                activeTextFieldValue = targetValue,
                canUndo = histories[tabId]?.canUndo == true,
                canRedo = histories[tabId]?.canRedo == true,
            )
        }
        checkOpenFiles()
    }

    fun save() {
        val st = _state.value
        val activeTab = st.tabs.find { it.id == st.activeTabId } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            saveTab(activeTab.id, SaveAction.SAVE) ?: return@launch
            if (st.autoFormatOnSave) {
                val updatedTab = _state.value.tabs.find { it.id == activeTab.id } ?: return@launch
                formatFileInPlace(updatedTab, savedTexts[activeTab.id] ?: updatedTab.content)
            }
        }
    }

    fun formatDocument() {
        val st = _state.value
        val activeTab = st.tabs.find { it.id == st.activeTabId } ?: return
        viewModelScope.launch(Dispatchers.IO) {
            saveTab(activeTab.id, SaveAction.FORMAT) ?: return@launch
            val updatedTab = _state.value.tabs.find { it.id == activeTab.id } ?: return@launch
            formatFileInPlace(updatedTab, savedTexts[activeTab.id] ?: updatedTab.content, showErrors = true)
        }
    }

    /** A formatter run: the shell command, the tool it needs and the Debian package that has it. */
    private data class Formatter(val command: String, val tool: String, val pkg: String)

    /**
     * Formats [tab]'s saved file with the language's formatter and loads the result.
     * [savedText] is what was just written: when the user has typed since, the result is
     * dropped rather than overwrite those edits. It never installs anything on its own
     * (an apt run killed by the timeout could leave dpkg broken): a missing tool is
     * reported with the package to install.
     */
    private suspend fun formatFileInPlace(tab: EditorTab, savedText: String, showErrors: Boolean = false) {
        val formatter = formatterFor(tab)
        if (formatter == null) {
            if (showErrors) showToast(strings.get(R.string.format_no_formatter))
            return
        }
        val filePath = tab.filePath
        if (filePath == null) {
            if (showErrors) showToast(strings.get(R.string.format_save_first))
            return
        }
        if (!linuxManager.isToolInstalled(formatter.tool)) {
            if (showErrors) showToast(strings.get(R.string.format_not_installed, formatter.tool, formatter.pkg))
            return
        }
        // Read back where the save wrote (a link is followed inside Debian, as the formatter sees it).
        val hostFile = hostFileOf(filePath)
        if (hostFile == null) {
            if (showErrors) showToast(strings.get(R.string.invalid_folder))
            return
        }
        // The formatter writes the file: nothing else reads or saves it meanwhile.
        diskMutex.withLock { try {
            val process = linuxManager.startProotProcess(formatter.command, mergeStderr = true)
            // Read the output on its own thread: reading it here would block until the
            // process ends, and the timeout below would never apply.
            val output = kotlinx.coroutines.coroutineScope {
                val reader = async(Dispatchers.IO) {
                    try { process.inputStream.bufferedReader().readText() } catch (_: Exception) { "" }
                }
                val exited = process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)
                if (!exited) process.destroyForcibly()
                val text = reader.await()
                if (exited) text else null
            }
            if (output == null) {
                if (showErrors) showToast(strings.get(R.string.format_tool_failed, formatter.tool))
                return
            }
            if (process.exitValue() != 0) {
                if (showErrors) {
                    val msg = output.lines().firstOrNull { it.isNotBlank() }?.take(120)
                    showToast(msg ?: strings.get(R.string.format_tool_failed, formatter.tool))
                }
                return
            }
            // The editor shows spaces; the file keeps its tabs (see diskText).
            val bytes = hostFile.readBytes()
            // Read back in the file's own encoding (a Latin-1 file stays Latin-1).
            val diskText = tab.charset?.let { cs -> runCatching { String(bytes, charset(cs)) }.getOrNull() }
                ?: String(bytes, Charsets.UTF_8)
            val formatted = Indentation.expandLeadingTabs(diskText, widthOf(tab))
            val version = FileVersion.of(bytes)
            withContext(Dispatchers.Main) {
                val current = _state.value.tabs.find { it.id == tab.id } ?: return@withContext
                if ((textFieldValues[tab.id]?.text ?: current.content) != savedText) {
                    // Typed meanwhile: the result is dropped, but it is no outside change.
                    setDiskVersion(tab.id, version)
                    return@withContext
                }
                // The formatter may have changed only the indentation (gofmt: spaces to tabs).
                val useTabs = Indentation.detect(diskText, tab.fileName)?.useTabs
                replaceText(tab.id, formatted, diskText) {
                    it.copy(indentWithTabs = useTabs ?: it.indentWithTabs, diskVersion = version)
                }
            }
        } catch (_: Exception) {
            if (showErrors) showToast(strings.get(R.string.format_tool_failed, formatter.tool))
        } }
    }

    /** Shows [msg]; one already waiting is kept, not replaced (two in a row both show). */
    private fun showToast(msg: String) {
        _state.update { it.copy(toastMessage = listOfNotNull(it.toastMessage, msg).joinToString("\n")) }
    }

    fun clearToast() {
        _state.update { it.copy(toastMessage = null) }
    }

    private fun formatterFor(tab: EditorTab): Formatter? {
        val path = tab.filePath ?: return null
        val quoted = shellQuote(path)
        val useTabs = tab.indentWithTabs
        val size = widthOf(tab)
        val clangStyle = if (useTabs) "UseTab: Always, IndentWidth: $size, TabWidth: $size"
            else "UseTab: Never, IndentWidth: $size, TabWidth: $size"
        return when (tab.language) {
            Language.C, Language.CPP ->
                Formatter("clang-format -style='{$clangStyle}' -i $quoted", "clang-format", "clang-format")
            Language.PYTHON ->
                Formatter("autopep8 --indent-size $size -i $quoted", "autopep8", "python3-autopep8")
            Language.GO -> Formatter("gofmt -w $quoted", "gofmt", "golang-go")
            Language.RUST -> {
                val tabArg = if (useTabs) "hard_tabs=true,tab_spaces=$size" else "hard_tabs=false,tab_spaces=$size"
                Formatter("rustfmt --config $tabArg $quoted", "rustfmt", "rustfmt")
            }
            Language.JAVASCRIPT ->
                if (linuxManager.isToolInstalled("prettier")) {
                    val prettierTab = if (useTabs) "--use-tabs --tab-width $size" else "--tab-width $size"
                    Formatter("prettier $prettierTab --write $quoted", "prettier", "node-prettier")
                } else {
                    Formatter("clang-format -style='{$clangStyle}' -i $quoted", "clang-format", "clang-format")
                }
            Language.TEXT -> null
        }
    }

    fun toggleAutoFormat() {
        _state.update { it.copy(autoFormatOnSave = !it.autoFormatOnSave) }
        persistState()
    }

    fun toggleLspForActiveTab() {
        val tab = _state.value.tabs.find { it.id == _state.value.activeTabId } ?: return
        val key = lspKeyFor(tab)
        if (lspOnFor(_state.value, key)) {
            setLspEnabled(key, false)
            return
        }
        // Off in the menu but maybe still switched on in the settings (an install that failed
        // or was cut off by the app being closed, Debian reinstalled): turning it on again
        // must offer the install again, as for a first use.
        setLspEnabled(key, true)
        if (_state.value.lspSuggestKey != key && _state.value.lspInstallStates[key] != LspInstallState.INSTALLED) {
            checkLspInstalled(key, askToInstall = true)
        }
    }

    fun isLspEnabledForActiveTab(): Boolean {
        val tab = _state.value.tabs.find { it.id == _state.value.activeTabId } ?: return false
        return lspOnFor(_state.value, lspKeyFor(tab))
    }

    /**
     * What the editor menu shows: the server is switched on AND present (or being installed).
     * The saved switch alone stays on after an install that failed or was cut off, so a
     * language could show LSP on with no server at all (seen with gopls on a phone).
     */
    private fun lspOnFor(s: EditorUiState, key: String): Boolean {
        if (s.lspConfigs[key]?.enabled != true) return false
        val install = s.lspInstallStates[key]
        return install == LspInstallState.INSTALLED || install == LspInstallState.INSTALLING
    }

    fun setAutoDetectIndent(enabled: Boolean) {
        _state.update { it.copy(autoDetectIndent = enabled) }
        persistState()
    }

    fun setIndentMode(mode: String) {
        _state.update { it.copy(indentMode = mode) }
        persistState()
    }

    fun setTabSize(size: Int) {
        _state.update { it.copy(tabSize = size.coerceIn(1, 8)) }
        persistState()
    }

    /** The proot folder a Save As keeps: the file's own, or the project folder for a new tab. */
    private fun saveAsDir(tab: EditorTab): String =
        tab.filePath?.substringBeforeLast('/')?.ifEmpty { "/" } ?: _state.value.defaultProjectDir.trimEnd('/').ifEmpty { "/" }

    /**
     * True when Save As of the active tab as [name] in [dir] (proot path; null = the
     * file's own folder) would replace a file other than the tab's own, so the dialog
     * asks first.
     */
    fun saveAsWouldReplace(dir: String?, name: String): Boolean {
        val tab = _state.value.tabs.find { it.id == _state.value.activeTabId } ?: return false
        val folder = dir ?: saveAsDir(tab)
        val path = folder.trimEnd('/') + "/" + name.trim()
        if (path == tab.filePath) return false
        return java.nio.file.Files.exists(
            File(linuxManager.rootfsDir, path.removePrefix("/")).toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS,
        )
    }

    fun saveAs(name: String) {
        val tab = _state.value.tabs.find { it.id == _state.value.activeTabId } ?: return
        saveAsToPath(saveAsDir(tab), name)
    }

    fun saveAsToPath(path: String, fileName: String) {
        val st = _state.value
        val trimmed = fileName.trim()
        if (!FileOps.isValidName(trimmed)) { showToast(strings.get(R.string.invalid_file_name)); return }
        // The folder is typed or picked: it must stay inside Debian ("/root/../.." would not).
        val folder = FileOps.normalizeProotPath(path)
        val fullPath = folder?.let { if (it == "/") "/$trimmed" else "$it/$trimmed" }
        if (fullPath == null || !isInsideRootfs(File(linuxManager.rootfsDir, fullPath.removePrefix("/")))) {
            showToast(strings.get(R.string.invalid_folder)); return
        }
        _state.update { s ->
            s.copy(tabs = s.tabs.map { t ->
                when {
                    t.id != st.activeTabId -> t
                    t.filePath == fullPath -> renamed(t, trimmed)
                    // Another file: replacing it was already confirmed (saveAsWouldReplace), and
                    // until it is written the tab holds text that is saved nowhere.
                    else -> {
                        savedTexts.remove(t.id)
                        renamed(t, trimmed).copy(filePath = fullPath, diskVersion = null, isModified = true)
                    }
                }
            })
        }
        save()
    }

    fun closeTab(id: String) {
        _state.value.tabs.find { it.id == id }?.let { tab ->
            val key = lspKeyFor(tab)
            val uri = lspUriFor(tab)
            viewModelScope.launch(Dispatchers.IO) { lsp.close(key, uri) }
        }
        textFieldValues.remove(id)
        histories.remove(id)
        savedTexts.remove(id)
        diskOriginals.remove(id)
        diskStamps.remove(id)
        _state.update { s ->
            val nt = s.tabs.filter { it.id != id }
            val nextId = if (s.activeTabId == id) nt.lastOrNull()?.id else s.activeTabId
            val nextValue = if (nextId == s.activeTabId) s.activeTextFieldValue
                else nextId?.let { textFieldValues[it] ?: TextFieldValue(nt.find { t -> t.id == it }?.content ?: "") } ?: TextFieldValue("")
            s.copy(
                tabs = nt,
                activeTabId = nextId,
                activeTextFieldValue = nextValue,
                canUndo = nextId?.let { histories[it]?.canUndo } == true,
                canRedo = nextId?.let { histories[it]?.canRedo } == true,
            )
        }
    }

    /**
     * [tab] under the file name [name]: its language follows the new extension (no known
     * extension: plain text), and a Makefile gets tab indentation.
     */
    private fun renamed(tab: EditorTab, name: String): EditorTab {
        val ext = name.substringAfterLast('.', "")
        val custom = _state.value.customLanguages.find { ext.isNotEmpty() && it.extension.equals(ext, ignoreCase = true) }
        val lang = Language.fromExtension(ext)
            ?: if (custom != null) (if (custom.name == tab.customLanguageName) tab.language else Language.C) else Language.TEXT
        return tab.copy(
            fileName = name, language = lang, customLanguageName = custom?.name,
            indentWithTabs = tab.indentWithTabs || Indentation.isMakefile(name),
        )
    }

    fun newTab(f: String = "untitled.js", customLangName: String? = null) {
        // A plain file name: "a/b" or ".." would be saved outside the project folder.
        if (!FileOps.isValidName(f.trim())) { showToast(strings.get(R.string.invalid_file_name)); return }
        // A custom language keeps the C-like highlighting it always had; any other
        // unknown extension is plain text.
        val lang = Language.fromExtension(f.substringAfterLast('.', ""))
            ?: if (customLangName != null) Language.JAVASCRIPT else Language.TEXT
        val customLang = customLangName?.let { name -> _state.value.customLanguages.find { it.name == name } }
        // A user-saved template for this language wins over the built-in Hello World.
        val key = templateKey(lang, customLangName)
        val template = _state.value.languageTemplates[key] ?: defaultTemplateFor(lang, customLang)
        val tab = EditorTab(
            fileName = f, language = lang, content = template, customLanguageName = customLangName,
            indentWithTabs = _state.value.indentMode == "tabs" || Indentation.isMakefile(f),
        )
        textFieldValues[tab.id] = TextFieldValue(template)
        _state.update { it.copy(tabs = it.tabs + tab, activeTabId = tab.id, activeTextFieldValue = TextFieldValue(template)) }
    }

    /** Key under which a language's template is stored (built-in name, or "custom:<name>"). */
    fun templateKey(lang: Language, customLangName: String?): String =
        if (customLangName != null) "custom:$customLangName" else lang.name

    /** The built-in Hello World for a language, used when no template was saved. */
    fun defaultTemplateFor(lang: Language, customLang: CustomLanguage? = null): String =
        if (customLang != null) CodeTemplates.templateFor(customLang.name, customLang.runTool, customLang.extension)
        else when (lang) {
            Language.C -> "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello, World!\\n\");\n    return 0;\n}\n"
            Language.CPP -> "#include <iostream>\n\nint main() {\n    std::cout << \"Hello, World!\" << std::endl;\n    return 0;\n}\n"
            Language.PYTHON -> "print(\"Hello, World!\")\n"
            Language.JAVASCRIPT -> "console.log('Hello, World!');\n"
            Language.GO -> "package main\n\nimport \"fmt\"\n\nfunc main() {\n    fmt.Println(\"Hello, World!\")\n}\n"
            Language.RUST -> "fn main() {\n    println!(\"Hello, World!\");\n}\n"
            Language.TEXT -> ""
        }

    /** Saves the active file's current content as the template for its language. */
    fun saveActiveAsTemplate() {
        val st = _state.value
        val tab = st.tabs.find { it.id == st.activeTabId } ?: return
        val content = textFieldValues[tab.id]?.text ?: tab.content
        val key = templateKey(tab.language, tab.customLanguageName)
        _state.update { it.copy(languageTemplates = it.languageTemplates + (key to content)) }
        persistState()
    }

    fun setTemplate(key: String, content: String) {
        _state.update { it.copy(languageTemplates = it.languageTemplates + (key to content)) }
        persistState()
    }

    fun clearTemplate(key: String) {
        _state.update { it.copy(languageTemplates = it.languageTemplates - key) }
        persistState()
    }

    fun renameTab(id: String, name: String) {
        val trimmed = name.trim()
        if (!FileOps.isValidName(trimmed)) { showToast(strings.get(R.string.invalid_file_name)); return }
        val tab = _state.value.tabs.find { it.id == id } ?: return
        if (trimmed == tab.fileName) return
        tab.filePath?.let { path ->
            // A saved file is renamed on disk too (never over another file), so the
            // next save cannot replace whatever already has the new name.
            val file = File(linuxManager.rootfsDir, path.removePrefix("/"))
            val renamed = File(file.parentFile, trimmed)
            if (java.nio.file.Files.exists(renamed.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
                showToast(strings.get(R.string.file_exists, trimmed)); return
            }
            if (file.isFile) { renameFile(file, trimmed); return }
        }
        _state.update { s -> s.copy(tabs = s.tabs.map {
            if (it.id == id) renamed(it, trimmed).copy(
                filePath = it.filePath?.let { p -> p.substringBeforeLast('/') + "/" + trimmed },
                isModified = true,
            ) else it
        }) }
    }

    private sealed interface Loaded {
        data class Text(val content: String, val charset: String?, val version: String) : Loaded
        data object TooLarge : Loaded
        data object Binary : Loaded
        data class Failed(val message: String) : Loaded
    }


    /** Reads [f] for the editor, refusing what it cannot edit: huge files and binaries (a.out). */
    private fun loadForEditing(f: File): Loaded = try {
        when {
            f.length() > MAX_OPEN_BYTES -> Loaded.TooLarge
            else -> {
                val bytes = f.readBytes()
                // A NUL byte in the first block: compiled programs, images, archives.
                if (bytes.take(8192).any { it == 0.toByte() }) Loaded.Binary
                else TextCodec.decode(bytes).let { (text, charset) -> Loaded.Text(text, charset, FileVersion.of(bytes)) }
            }
        }
    } catch (e: Exception) {
        Loaded.Failed(e.message ?: e.javaClass.simpleName)
    }

    /** Opens [f] in a tab (or shows the tab that has it). The file is read off the main thread. */
    fun openFile(f: File) {
        tabForFile(f)?.let { selectTab(it.id); checkOpenFiles(); return }
        val key = f.absolutePath
        if (!opening.add(key)) return
        viewModelScope.launch {
            try {
                // The tab shows the file a save writes: a link is followed inside Debian (an
                // absolute target means Debian's file, not Android's), never out of it.
                val loaded = withContext(Dispatchers.IO) { prootPathOf(f)?.let(::hostFileOf)?.let(::loadForEditing) }
                when (loaded) {
                    null -> showToast(strings.get(R.string.invalid_folder))
                    is Loaded.Text -> {
                        // Opened meanwhile (another tap): just show it.
                        tabForFile(f)?.let { selectTab(it.id); return@launch }
                        addFileTab(f, loaded)
                    }
                    else -> reportNotLoaded(loaded, f.name)
                }
            } finally {
                opening.remove(key)
            }
        }
    }

    /** Says why [name] cannot be shown in the editor. */
    private fun reportNotLoaded(loaded: Loaded, name: String) {
        when (loaded) {
            Loaded.TooLarge -> showToast(strings.get(R.string.file_too_large, name, MAX_OPEN_LABEL))
            Loaded.Binary -> showToast(strings.get(R.string.file_binary, name))
            is Loaded.Failed -> showToast(strings.get(R.string.term_error_generic, loaded.message))
            is Loaded.Text -> {}
        }
    }

    /** How the editor shows a file: its indentation tabs as spaces, and what to give back on save. */
    private class Indented(val useTabs: Boolean, val width: Int?, val content: String)

    /** [raw] as shown in the editor; a file without any indentation keeps the one of its [tab]. */
    private fun indented(raw: String, tab: EditorTab): Indented = indented(raw, tab.fileName, tab.indentWithTabs, tab.tabWidth)

    private fun indented(raw: String, name: String, knownTabs: Boolean = false, knownWidth: Int? = null): Indented {
        val s = _state.value
        // Tabs are always detected, even with auto-detect off: saving must give them back.
        val detected = Indentation.detect(raw, name)
        val useTabs = detected?.useTabs ?: knownTabs
        // The file's own indent width when auto-detect is on (per tab, not the global setting).
        val width = if (detected == null) knownWidth else detected.width.takeIf { s.autoDetectIndent && !useTabs }
        // Only a tab-indented file shows its indentation tabs as spaces: saving turns them
        // back (diskText). Any other tab stays a tab, so saving never rewrites it.
        return Indented(useTabs, width, if (useTabs) Indentation.expandLeadingTabs(raw, width ?: s.tabSize) else raw)
    }

    private fun addFileTab(f: File, loaded: Loaded.Text) {
        val prootPath = prootPathOf(f)
        val ext = f.extension
        // Kotlin owns both .kt (program) and .kts (script), though its catalog entry
        // lists only "kt"; match either so a .kts opens as Kotlin.
        val matchingCustom = _state.value.customLanguages.find { it.extension.equals(ext, ignoreCase = true) }
            ?: _state.value.customLanguages.find { it.name.equals("Kotlin", true) && ext.lowercase() in setOf("kt", "kts") }
        // A custom language keeps its C-like highlighting; anything else unknown is text.
        val lang = Language.fromExtension(ext) ?: if (matchingCustom != null) Language.C else Language.TEXT
        val shown = indented(loaded.content, f.name)
        val content = shown.content
        val tab = EditorTab(
            fileName = f.name, language = lang, content = content, filePath = prootPath,
            customLanguageName = matchingCustom?.name, indentWithTabs = shown.useTabs, tabWidth = shown.width,
            charset = loaded.charset, diskVersion = loaded.version,
        )
        textFieldValues[tab.id] = TextFieldValue(content)
        savedTexts[tab.id] = content
        diskOriginals[tab.id] = loaded.content
        _state.update { it.copy(tabs = it.tabs + tab, activeTabId = tab.id, activeTextFieldValue = TextFieldValue(content)) }
        prootPath?.let { addRecentFile(it) }
    }

    fun openFileFromProotPath(path: String) {
        // Checked the way the shell sees it (a link to "/usr/..." is Debian's /usr).
        if (hostFileOf(path)?.isFile == true) openFile(File(linuxManager.rootfsDir, path.removePrefix("/")))
    }

    /** [path] itself or anything inside it, mapped to the same place under [to]; null if unrelated. */
    private fun relocated(path: String, from: String, to: String): String? = when {
        path == from -> to
        path.startsWith("$from/") -> to + path.substring(from.length)
        else -> null
    }

    /**
     * After a file or folder moved from [from] to [to] (proot paths), makes the open tabs,
     * recent files and build groups that point at it, or inside it, follow.
     */
    private fun relocatePaths(from: String, to: String) {
        _state.update { s ->
            s.copy(
                tabs = s.tabs.map { t -> t.filePath?.let { relocated(it, from, to) }?.let { t.copy(filePath = it) } ?: t },
                recentFiles = s.recentFiles.map { relocated(it, from, to) ?: it },
                buildGroups = s.buildGroups.map { g -> g.copy(files = g.files.map { relocated(it, from, to) ?: it }) },
                saveCount = s.saveCount + 1,
            )
        }
    }

    fun renameFile(f: File, newName: String) {
        val trimmed = newName.trim()
        if (trimmed == f.name) return
        if (!FileOps.isValidName(trimmed)) { showToast(strings.get(R.string.invalid_file_name)); return }
        val newFile = File(f.parent, trimmed)
        // A dangling link counts as taken: renaming over it would replace it.
        if (java.nio.file.Files.exists(newFile.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) {
            showToast(strings.get(R.string.file_exists, trimmed)); return
        }
        val isDir = f.isDirectory
        val tab = if (isDir) null else tabForFile(f)
        val oldProot = prootPathOf(f)
        if (!f.renameTo(newFile)) { showToast(strings.get(R.string.rename_failed, f.name)); return }
        val newProot = prootPathOf(newFile)
        if (oldProot != null && newProot != null) relocatePaths(oldProot, newProot)
        if (tab != null) {
            _state.update { s ->
                s.copy(tabs = s.tabs.map { if (it.id == tab.id) renamed(it, trimmed).copy(filePath = newProot) else it })
            }
        }
        _state.update { it.copy(saveCount = it.saveCount + 1) }
    }

    /**
     * Deletes a file, or a folder with everything in it (symbolic links are removed, never
     * followed). Tabs of what was deleted close. Runs off the main thread.
     */
    fun deleteFile(f: File) {
        val path = prootPathOf(f)
        val isDir = f.isDirectory && !java.nio.file.Files.isSymbolicLink(f.toPath())
        val toClose = if (isDir && path != null) {
            _state.value.tabs.filter { t -> t.filePath?.let { relocated(it, path, path) } != null }
        } else listOfNotNull(tabForFile(f))
        viewModelScope.launch {
            withContext(Dispatchers.IO) { if (isDir) FileOps.deleteTreeNoFollow(f) else f.delete() }
            toClose.forEach { closeTab(it.id) }
            _state.update { it.copy(saveCount = it.saveCount + 1) }
        }
    }

    /**
     * Moves [src] into [targetDirProot] (a proot directory path), keeping its name.
     * Open tabs, recent files and build groups that point at it (or inside it, for a
     * folder) follow. Returns false on a name clash in the target or an I/O failure.
     */
    fun moveFile(src: File, targetDirProot: String): Boolean {
        val rootfs = linuxManager.rootfsDir
        if (!src.exists()) return false
        val oldProot = "/" + src.relativeTo(rootfs).path.trimStart('/')
        val destDir = File(rootfs, targetDirProot.removePrefix("/"))
        val dest = File(destDir, src.name)
        if (dest.absolutePath == src.absolutePath) return true
        // A folder cannot go inside itself.
        if (destDir.absolutePath == src.absolutePath || destDir.absolutePath.startsWith(src.absolutePath + File.separator)) return false
        if (!destDir.exists() && !destDir.mkdirs()) return false
        // A dangling link counts as taken (as in renameFile): moving over it would replace it.
        if (java.nio.file.Files.exists(dest.toPath(), java.nio.file.LinkOption.NOFOLLOW_LINKS)) return false
        val moved = src.renameTo(dest) ||
            // Links are copied as links: copyRecursively followed them (a link to /usr copied all of /usr).
            runCatching { FileOps.copyTreeNoFollow(src, dest) && FileOps.deleteTreeNoFollow(src) }.getOrDefault(false)
        if (!moved) return false
        val newProot = "/" + dest.relativeTo(rootfs).path.trimStart('/')
        relocatePaths(oldProot, newProot)
        return true
    }

    fun shareCode() {
        val st = _state.value
        val activeTab = st.tabs.find { it.id == st.activeTabId } ?: return
        val code = st.activeTextFieldValue.text
        // An Intent travels through a ~1 MB binder buffer: a big file goes as a file.
        if (code.length > MAX_SHARED_TEXT) {
            viewModelScope.launch(Dispatchers.IO) {
                val file = try {
                    // Its own folder: sharing a folder clears only the zips (shareFolderAsZip).
                    File(sharedDir("text"), activeTab.fileName.ifEmpty { "code.txt" }).also { it.writeText(code) }
                } catch (_: Exception) { null }
                withContext(Dispatchers.Main) {
                    if (file != null) startShare(file, "text/plain") else showToast(strings.get(R.string.share_failed, activeTab.fileName))
                }
            }
            return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, activeTab.fileName)
            putExtra(Intent.EXTRA_TEXT, code)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, strings.get(R.string.share_file_title, activeTab.fileName))
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        getApplication<Application>().startActivity(chooser)
    }

    fun shareFile(f: File) {
        if (!f.exists()) return
        if (f.isDirectory) { shareFolderAsZip(f); return }
        startShare(f, "application/octet-stream")
    }

    /** Zips [dir] into the app cache (off the main thread) and shares the archive. */
    /**
     * A folder under cache/shared (the FileProvider's area) for one kind of share. Each kind
     * keeps only its latest file, without touching the others: a text still being read by
     * the app it went to is not deleted by the next folder share.
     */
    private fun sharedDir(kind: String): File =
        File(File(getApplication<Application>().cacheDir, "shared"), kind).apply {
            FileOps.deleteTreeNoFollow(this)
            mkdirs()
        }

    private fun shareFolderAsZip(dir: File) {
        viewModelScope.launch(Dispatchers.IO) {
            val outDir = sharedDir("zips")
            val zip = File(outDir, dir.name.ifEmpty { "project" } + ".zip")
            try {
                zipFolder(dir, zip)
            } catch (e: Exception) {
                zip.delete()
                appendTerminal(">>> ${strings.get(R.string.term_error_generic, e.message ?: e.javaClass.simpleName)}\r\n", _state.value.activeTerminalId)
                return@launch
            }
            withContext(Dispatchers.Main) { startShare(zip, "application/zip") }
        }
    }

    /**
     * Writes [dir] into [zip] with paths relative to the folder's parent, so it unzips
     * into a folder of the same name. Symlinks are not followed (no loops, nothing from
     * outside the folder); empty folders are kept.
     */
    private fun zipFolder(dir: File, zip: File) {
        val root = dir.toPath()
        val base = root.parent ?: root
        java.util.zip.ZipOutputStream(zip.outputStream().buffered()).use { out ->
            java.nio.file.Files.walk(root).use { paths ->
                paths.forEach { p ->
                    val name = base.relativize(p).toString().replace(File.separatorChar, '/')
                    when {
                        java.nio.file.Files.isDirectory(p, java.nio.file.LinkOption.NOFOLLOW_LINKS) ->
                            out.putNextEntry(java.util.zip.ZipEntry("$name/")).also { out.closeEntry() }
                        java.nio.file.Files.isRegularFile(p, java.nio.file.LinkOption.NOFOLLOW_LINKS) -> {
                            out.putNextEntry(java.util.zip.ZipEntry(name))
                            java.nio.file.Files.copy(p, out)
                            out.closeEntry()
                        }
                    }
                }
            }
        }
    }

    private fun startShare(f: File, mime: String) {
        val app = getApplication<Application>()
        // A link to outside the shared areas (or a file gone meanwhile) is refused by the provider.
        val uri = try {
            androidx.core.content.FileProvider.getUriForFile(app, "${app.packageName}.fileprovider", f)
        } catch (_: IllegalArgumentException) {
            showToast(strings.get(R.string.share_failed, f.name)); return
        }
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            // Lets the share sheet itself read the file for its preview, not only the target app.
            clipData = android.content.ClipData.newRawUri(f.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val chooser = Intent.createChooser(intent, strings.get(R.string.share_file_title, f.name))
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        app.startActivity(chooser)
    }

    fun runInteractive() {
        val st = _state.value
        val activeTab = st.tabs.find { it.id == st.activeTabId } ?: return

        viewModelScope.launch(Dispatchers.IO) {
            // Each interactive click starts fresh: if a REPL is already open, exit it
            // first (otherwise the new command would be typed into that REPL and error)
            // and wait for the shell prompt to return before launching the new one.
            if (_state.value.isInteractiveMode) {
                val s0 = activeSession
                val q0 = _state.value.interactiveQuit
                s0?.write("\u0003")
                kotlinx.coroutines.delay(150)
                if (q0 != null) s0?.write("$q0\n") else s0?.write("\u0004")
                _state.update { it.copy(isInteractiveMode = false, interactiveQuit = null) }
                kotlinx.coroutines.withTimeoutOrNull(5000) {
                    terminals.events.first { it.text.contains("@SlayerEditor") }
                }
                kotlinx.coroutines.delay(150)
            }

            val path = saveTab(activeTab.id, SaveAction.RUN_INTERACTIVE) ?: return@launch
            val dir = shellQuote(path.substringBeforeLast('/').ifEmpty { "/" })
            val file = shellQuote(path.substringAfterLast('/'))

            val customLang = activeTab.customLanguageName?.let { name ->
                st.customLanguages.find { it.name == name }
            }
            val lang = activeTab.language
            val ext = activeTab.fileName.substringAfterLast('.', "").lowercase()
            val command = if (customLang != null) {
                interactiveCommandFor(customLang, dir, file, ext)
            } else when (lang) {
                Language.PYTHON -> "cd $dir && ${toolAndFlags(lang, st).first} -i $file"
                // gjs has no usable REPL; Node does. Only offer interactive with Node.
                Language.JAVASCRIPT -> nodeBin()?.let { "cd $dir && $it" }
                else -> null
            }
            if (command != null) {
                // The Kotlin REPL (old JLine) ignores Ctrl+D; Stop quits it with :quit.
                val quit = if (customLang != null && isKotlin(customLang)) ":quit" else null
                val session = activeSession ?: return@launch
                if (!shellIsInForeground(session)) {
                    showToast(strings.get(R.string.terminal_busy))
                    return@launch
                }
                _state.update { it.copy(isInteractiveMode = true, interactiveQuit = quit) }
                session.write(CLEAR_LINE + command + "\n")
                // Load the file into the REPL once it is ready, so its output shows and its
                // definitions stay available (like python3 -i): Kotlin :load, Node .load.
                // cwd is the file's dir, so the bare file name works.
                val name = path.substringAfterLast('/')
                val autoLoad: Pair<String, String>? = when {
                    customLang != null && isKotlin(customLang) && ext == "kts" -> "Welcome to Kotlin" to ":load $name"
                    customLang == null && lang == Language.JAVASCRIPT && nodeBin() != null -> "Welcome to Node.js" to ".load $name"
                    else -> null
                }
                if (autoLoad != null) {
                    val (marker, loadCmd) = autoLoad
                    launch {
                        kotlinx.coroutines.withTimeoutOrNull(20000) {
                            terminals.events.first { it.text.contains(marker) }
                        }
                        kotlinx.coroutines.delay(250)
                        session.write("$loadCmd\n")
                    }
                }
            }
        }
    }

    fun reorderTabs(from: Int, to: Int) {
        _state.update { s ->
            // A drag computed on an older list (a tab closed meanwhile) changes nothing.
            if (from !in s.tabs.indices || to !in s.tabs.indices) return@update s
            val mutable = s.tabs.toMutableList()
            val tab = mutable.removeAt(from)
            mutable.add(to, tab)
            s.copy(tabs = mutable)
        }
    }

    fun toggleTheme() { _state.update { it.copy(isDarkTheme = !it.isDarkTheme) } }
    fun setFontSize(size: Float) { _state.update { it.copy(fontSize = snap(size, 1f).coerceIn(8f, 32f)) } }

    fun toggleAssistantBar() { _state.update { it.copy(hideAssistantBar = !it.hideAssistantBar) } }
    fun toggleScreenKeyboardLock() { _state.update { it.copy(isScreenKeyboardLocked = !it.isScreenKeyboardLocked) } }
    fun setBlockDestructiveCommands(block: Boolean) { _state.update { it.copy(blockDestructiveCommands = block) } }
    fun setButtonScale(s: Float) { _state.update { it.copy(buttonScale = snap(s, 0.01f).coerceIn(0.8f, 2f)) } }
    fun setTerminalButtonScale(s: Float) { _state.update { it.copy(terminalButtonScale = snap(s, 0.01f).coerceIn(0.8f, 2f)) } }
    fun setToolbarSpacing(s: Float) { _state.update { it.copy(toolbarSpacing = snap(s, 0.01f).coerceIn(0.4f, 1.5f)) } }
    fun setConsoleSpacing(s: Float) { _state.update { it.copy(consoleSpacing = snap(s, 0.01f).coerceIn(0.4f, 1.5f)) } }
    fun setToolbarSpacerMin(dp: Float) { _state.update { it.copy(toolbarSpacerMin = snap(dp, 1f).coerceIn(0f, 48f)) } }
    fun setConsoleSpacerMin(dp: Float) { _state.update { it.copy(consoleSpacerMin = snap(dp, 1f).coerceIn(0f, 48f)) } }
    // Turning automatic off starts the manual slider at the value in use, so nothing jumps.
    fun setToolbarSpacingAuto(on: Boolean) {
        _state.update { if (on) it.copy(toolbarSpacingAuto = true) else it.copy(toolbarSpacingAuto = false, toolbarSpacing = it.toolbarSpacingEffective) }
    }
    fun setConsoleSpacingAuto(on: Boolean) {
        _state.update { if (on) it.copy(consoleSpacingAuto = true) else it.copy(consoleSpacingAuto = false, consoleSpacing = it.consoleSpacingEffective) }
    }
    fun reportToolbarSpacing(v: Float) { _state.update { if (it.toolbarSpacingEffective == v) it else it.copy(toolbarSpacingEffective = v) } }
    fun reportConsoleSpacing(v: Float) { _state.update { if (it.consoleSpacingEffective == v) it else it.copy(consoleSpacingEffective = v) } }
    fun setLanguageFlags(l: Language, f: String) {
        _state.update { s ->
            val flags = s.languageFlags
            val updated = when (l) {
                Language.C -> flags.copy(c = f)
                Language.CPP -> flags.copy(cpp = f)
                Language.RUST -> flags.copy(rust = f)
                Language.GO -> flags.copy(go = f)
                Language.JAVASCRIPT -> flags.copy(javascript = f)
                Language.PYTHON -> flags.copy(python = f)
                Language.TEXT -> flags
            }
            s.copy(languageFlags = updated)
        }
    }
    fun setLanguageToolConfig(langName: String, config: LanguageToolConfig) {
        _state.update { it.copy(languageToolConfigs = it.languageToolConfigs + (langName to config)) }
    }

    fun setThemePreset(p: ThemePreset) { _state.update { it.copy(themePreset = p) } }
    fun setDockPosition(p: DockPosition) { _state.update { it.copy(dockPosition = p) } }
    fun adjustTerminalRatio(delta: Float, total: Float) {
        if (total > 0) _state.update { it.copy(terminalRatio = (it.terminalRatio - (delta / total)).coerceIn(0.1f, 0.9f)) }
    }
    fun setFontFamily(f: String) { _state.update { it.copy(fontFamily = f) } }
    fun setTerminalFontFamily(f: String) { _state.update { it.copy(terminalFontFamily = f) } }
    fun setTerminalFontSize(s: Float) { _state.update { it.copy(terminalFontSize = snap(s, 1f).coerceIn(8f, 32f)) } }
    fun toggleLineNumbers() { _state.update { it.copy(showLineNumbers = !it.showLineNumbers) } }
    fun toggleWordWrap() { _state.update { it.copy(wordWrap = !it.wordWrap) } }
    fun setUiScale(s: Float) { _state.update { it.copy(uiScale = snap(s, 0.01f).coerceIn(0.8f, 1.5f)) } }
    fun setCursorBlinkMode(mode: CursorBlinkMode) { _state.update { it.copy(cursorBlinkMode = mode) } }
    fun setToolbarOrder(order: List<ToolbarItem>) { _state.update { it.copy(toolbarOrder = order) } }
    fun setToolbarOverflow(items: Set<ToolbarItem>) { _state.update { it.copy(toolbarOverflow = items) } }
    fun setConsoleOrder(order: List<ConsoleItem>) { _state.update { it.copy(consoleOrder = order) } }
    fun setConsoleOverflow(items: Set<ConsoleItem>) { _state.update { it.copy(consoleOverflow = items) } }
    fun addCustomLanguage(name: String, tool: String, extension: String, flags: String) {
        _state.update { it.copy(customLanguages = it.customLanguages + CustomLanguage(name.trim(), tool.trim(), extension.trim().removePrefix("."), flags.trim())) }
    }
    fun removeCustomLanguage(name: String) {
        val key = customLspKey(name)
        _state.update { it.copy(lspConfigs = it.lspConfigs - key, lspInstallStates = it.lspInstallStates - key) }
        viewModelScope.launch(Dispatchers.IO) { lsp.stop(key) }
        prefs.edit { putStringSet(LANGS_REMOVED_KEY, removedLanguages() + name) }
        _state.update { it.copy(customLanguages = it.customLanguages.filter { cl -> cl.name != name }) }
    }
    fun updateCustomLanguageFlags(name: String, flags: String) {
        _state.update { s ->
            s.copy(customLanguages = s.customLanguages.map { if (it.name == name) it.copy(flags = flags) else it })
        }
    }
    fun updateCustomLanguage(oldName: String, newName: String, tool: String, extension: String, flags: String, compiled: Boolean) {
        val oldKey = customLspKey(oldName)
        val newKey = customLspKey(newName.trim())
        if (oldKey != newKey) {
            _state.update { s ->
                val cfg = s.lspConfigs[oldKey]
                s.copy(lspConfigs = if (cfg != null) s.lspConfigs - oldKey + (newKey to cfg) else s.lspConfigs)
            }
            viewModelScope.launch(Dispatchers.IO) { lsp.stop(oldKey) }
        }
        _state.update { s ->
            s.copy(customLanguages = s.customLanguages.map {
                if (it.name == oldName) CustomLanguage(newName.trim(), tool.trim(), extension.trim().removePrefix("."), flags.trim(), compiled) else it
            })
        }
    }
    fun resetDefaults() {
        val languageBefore = _state.value.appLanguage
        _state.update {
            it.copy(
                fontSize = 14f, fontFamily = "Hack", terminalFontFamily = "Hack", terminalFontSize = 12f,
                showLineNumbers = true, wordWrap = false,
                hideAssistantBar = true, languageFlags = LanguageFlags(),
                appLanguage = "system",
                toolbarOrder = ToolbarItem.DEFAULT,
                toolbarOverflow = ToolbarItem.DEFAULT_OVERFLOW,
                consoleOrder = ConsoleItem.DEFAULT,
                consoleOverflow = ConsoleItem.DEFAULT_OVERFLOW,
                toolbarSpacing = 1f,
                consoleSpacing = 1f,
                toolbarSpacerMin = 0f,
                consoleSpacerMin = 0f,
                toolbarSpacingAuto = true,
                consoleSpacingAuto = true,
                languageToolConfigs = emptyMap(),
                codeCompletionEnabled = true,
                autoClosingPairsEnabled = true,
                codeFoldingEnabled = true,
                bracketMatchingEnabled = true,
            )
        }
        if (languageBefore != "system") languageChanged("system")
    }
    fun toggleCodeCompletion() { _state.update { it.copy(codeCompletionEnabled = !it.codeCompletionEnabled) } }
    fun toggleAutoClosingPairs() { _state.update { it.copy(autoClosingPairsEnabled = !it.autoClosingPairsEnabled) } }
    fun toggleCodeFolding() { _state.update { it.copy(codeFoldingEnabled = !it.codeFoldingEnabled) } }
    fun toggleBracketMatching() { _state.update { it.copy(bracketMatchingEnabled = !it.bracketMatchingEnabled) } }

    /** False (with a message) when [path] cannot be the project folder: see [FileOps.projectDirOrNull]. */
    fun setDefaultProjectDir(path: String): Boolean {
        val dir = FileOps.projectDirOrNull(path.trim().ifEmpty { DEFAULT_PROJECT_DIR })
            ?.takeIf { isInsideRootfs(File(linuxManager.rootfsDir, it.removePrefix("/"))) }
        if (dir == null) {
            showToast(strings.get(R.string.invalid_project_dir))
            return false
        }
        _state.update { it.copy(defaultProjectDir = dir) }
        return true
    }

    fun listProotDirectory(path: String): List<File> {
        val dir = File(linuxManager.rootfsDir, path.removePrefix("/"))
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()?.sortedWith(compareBy<File> { !it.isDirectory }.thenBy { it.name }) ?: emptyList()
    }

    fun projectDirectory(): File = projectDir
    fun rootfsDir(): File = linuxManager.rootfsDir

    /** Rewrites ~/.bashrc, /etc/hosts and the apt sources (each old one kept as .bak) and says so. */
    fun resetLinuxConfigs() {
        viewModelScope.launch(Dispatchers.IO) {
            val ok = try { linuxManager.resetConfigs(); true } catch (_: Exception) { false }
            installShellGuard()
            showToast(strings.get(if (ok) R.string.reset_linux_configs_done else R.string.term_error_generic, ""))
        }
    }

    /** Something is installing (apt in a terminal, the package picker, a language server). */
    private fun installsRunning(): Boolean {
        val s = _state.value
        return s.installStatus != null || s.isInstallingCompilers ||
            s.lspInstallStates.values.any { it == LspInstallState.INSTALLING || it == LspInstallState.REMOVING } ||
            packageToolsRun()
    }

    /** apt, dpkg, pip or npm is in the foreground of a terminal, or a language server is being installed. */
    private fun packageToolsRun(): Boolean = lspProcesses.any { it.isAlive } ||
        com.slayereditor.app.engine.ProcScan.groupsRun(
            terminals.all().map { it.foregroundGroup() }.filter { it > 0 }.toSet()
        )

    fun resetLinuxEnvironment() {
        if (_state.value.isSettingUp) return
        // Deleting Debian under a running apt would leave dpkg broken if the download fails.
        if (installsRunning()) { showToast(strings.get(R.string.terminal_busy)); return }
        viewModelScope.launch {
            // End the session loop first so killing the shell doesn't respawn it
            // inside a rootfs that is being deleted.
            shellGeneration++
            _state.update { it.copy(isSettingUp = true, lspInstallStates = emptyMap()) }
            withContext(Dispatchers.IO) { lsp.stopAll() }
            // Keep only the first tab; every shell lives in the rootfs being deleted.
            val main = mainSessionId
            val extra = _state.value.terminalTabs.filter { it != main }
            extra.forEach { id ->
                shellLoops.remove(id)
                runningCollectors.remove(id)?.cancel()
            }
            _state.update { it.copy(terminalTabs = listOf(main), activeTerminalId = main) }
            // Ending a shell can take a few hundred ms (SIGHUP, then SIGTERM): not on the main thread.
            withContext(Dispatchers.IO) {
                extra.forEach { terminals.close(it) }
                terminals[main]?.stop()
            }
            appendTerminal("\r\n>>> ${strings.get(R.string.term_reinstalling_debian)}\r\n")
            // A fresh Debian is a fresh start: offer the starter file again once it is ready.
            prefs.edit { putBoolean(STARTER_OPENED_KEY, false) }
            // The project folders survive the reinstall (moved out and back).
            val keep = listOf(_state.value.defaultProjectDir, DEFAULT_PROJECT_DIR)
            val ok = linuxManager.resetEnvironment(keep) { progress ->
                appendTerminal(">>> $progress\r\n")
                _state.update { it.copy(installStatus = progress) }
            }
            _state.update { it.copy(installStatus = null) }
            if (ok) {
                installShellGuard()
                _state.update { it.copy(isSettingUp = false) }
                startShell()
            } else {
                _state.update { it.copy(isSettingUp = false) }
                appendTerminal(">>> ${strings.get(R.string.term_reinstall_failed)}\r\n")
                // The image never arrived, so the old Debian is still there: give its shell back.
                if (linuxManager.isInstalled()) {
                    prefs.edit { putBoolean(STARTER_OPENED_KEY, true) }
                    installShellGuard()
                    startShell()
                }
            }
        }
    }

    /** The activity came on screen (true) or left it (false). */
    fun setAppVisible(visible: Boolean) {
        appVisible.value = visible
    }

    /**
     * Starts the install service now if something installs, while the activity is still
     * visible (from onPause): once it is in the background Android 12+ refuses to start a
     * foreground service, so an `apt upgrade` typed just before leaving was unprotected.
     */
    fun checkInstallsNow() {
        if (installServiceOn || !installsRunning()) return
        maybeAskNotificationPermission()
        installServiceOn = InstallService.start(getApplication(), by = this)
    }

    /**
     * Keeps the app alive in the background while packages install: the Debian setup,
     * the package picker's install, a language server install, or apt/dpkg/pip/npm typed
     * in any terminal. Checked every 2 s while the app is on screen (nothing new can be
     * typed when it is not) or while the service runs; the service stops once nothing has
     * been installing for a few checks in a row (between `apt update; apt upgrade` the
     * prompt is back for a moment).
     */
    private fun watchInstalls() {
        viewModelScope.launch(Dispatchers.IO) {
            val app = getApplication<Application>()
            var idleChecks = 0
            while (true) {
                if (!installServiceOn && !appVisible.value) appVisible.first { it }
                if (installsRunning()) {
                    idleChecks = 0
                    if (!installServiceOn) {
                        maybeAskNotificationPermission()
                        installServiceOn = InstallService.start(app, by = this@EditorViewModel)
                    }
                } else if (!installServiceOn) {
                    // The text of an install too short for the service is not the next one's.
                    InstallService.update(app, null)
                } else if (++idleChecks >= IDLE_CHECKS) {
                    InstallService.stop(app, by = this@EditorViewModel)
                    installServiceOn = false
                }
                kotlinx.coroutines.delay(installPollMs)
            }
        }
    }

    /**
     * The first time an install starts, Android 13+ is asked to show its notification
     * ("Installing packages"); it is off until the user allows it. Asked once per install
     * of the app, by the activity when it is on screen (a request made in the background
     * would be lost): denied, the install still runs in the background, just without the
     * notification.
     */
    private fun maybeAskNotificationPermission() {
        if (android.os.Build.VERSION.SDK_INT < 33) return
        val app = getApplication<Application>()
        val granted = androidx.core.content.ContextCompat.checkSelfPermission(
            app, android.Manifest.permission.POST_NOTIFICATIONS,
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (granted || installPrefs.getBoolean(NOTIFICATION_ASKED_KEY, false)) return
        _notificationPermissionWanted.value = true
    }

    /** The activity showed the notification permission request. */
    fun notificationPermissionAsked() {
        installPrefs.edit { putBoolean(NOTIFICATION_ASKED_KEY, true) }
        _notificationPermissionWanted.value = false
    }

    override fun onCleared() {
        // viewModelScope is already cancelled here: nothing follows what an install prints
        // now, so its notification goes back to the general text.
        val app = getApplication<Application>()
        InstallService.update(app, null)
        kotlinx.coroutines.CoroutineScope(Dispatchers.IO).launch {
            lsp.stopAll()
            // The app was swiped away. An install still running goes on, and keeps its service
            // (and the process) until it ends; the Debian setup, which ran in viewModelScope,
            // ended with it.
            var idleChecks = 0
            while (idleChecks < IDLE_CHECKS) {
                kotlinx.coroutines.delay(installPollMs)
                if (packageToolsRun()) idleChecks = 0 else idleChecks++
            }
            InstallService.stop(app, by = this@EditorViewModel)
        }
    }

    // ── Language servers (LSP) ──

    fun customLspKey(customName: String) = "custom:$customName"

    private fun lspKeyFor(tab: EditorTab): String =
        tab.customLanguageName?.let { customLspKey(it) } ?: tab.language.name

    private fun lspUriFor(tab: EditorTab): String {
        val path = tab.filePath ?: (_state.value.defaultProjectDir.trimEnd('/') + "/" + tab.fileName)
        return LspText.uriForPath(path)
    }

    private fun lspLanguageId(tab: EditorTab): String {
        val ext = tab.fileName.substringAfterLast('.', "").lowercase()
        if (tab.customLanguageName != null) return ext.ifEmpty { tab.customLanguageName.lowercase() }
        return when (ext) {
            // A .h beside C++ sources (and no C ones) is C++ to the language server.
            "h" -> tab.filePath?.substringBeforeLast('/')?.let(::headerLanguageOf) ?: "c"
            "ts" -> "typescript"
            "tsx" -> "typescriptreact"
            "jsx" -> "javascriptreact"
            else -> when (tab.language) {
                Language.C -> "c"
                Language.CPP -> "cpp"
                Language.PYTHON -> "python"
                Language.JAVASCRIPT -> "javascript"
                Language.GO -> "go"
                Language.RUST -> "rust"
                Language.TEXT -> "plaintext"
            }
        }
    }

    private fun headerLanguageOf(dir: String): String {
        val folder = File(linuxManager.rootfsDir, dir.removePrefix("/"))
        val stamp = folder.lastModified()
        headerLanguages[dir]?.takeIf { it.first == stamp }?.let { return it.second }
        val exts = folder.list().orEmpty().map { it.substringAfterLast('.', "").lowercase() }
        val lang = if (exts.any { it in setOf("cpp", "cc", "cxx") } && "c" !in exts) "cpp" else "c"
        headerLanguages[dir] = stamp to lang
        return lang
    }

    fun lspPresetsFor(key: String): List<LspPreset> {
        Language.entries.find { it.name == key }?.let { return LspPreset.forLanguage(it) }
        if (key.startsWith("custom:")) {
            val name = key.removePrefix("custom:")
            Language.entries.find { it.displayName.equals(name, ignoreCase = true) }
                ?.let { return LspPreset.forLanguage(it) }
        }
        return emptyList()
    }

    /** The server a language's config resolves to, whether or not it is enabled. */
    fun lspServerFor(key: String, config: LspConfig = _state.value.lspConfigs[key] ?: LspConfig()): LspServerSpec? =
        lspServersFor(key, config).firstOrNull()

    fun lspServersFor(key: String, config: LspConfig = _state.value.lspConfigs[key] ?: LspConfig()): List<LspServerSpec> {
        val presets = lspPresetsFor(key)
        val preset = if (config.preset == LspPreset.CUSTOM) null
            else LspPreset.byId(config.preset)?.takeIf { it in presets } ?: presets.firstOrNull()
        val fallbackFlags = Language.entries.find { it.name == key }
            ?.takeIf { it == Language.C || it == Language.CPP }
            ?.let { lang ->
                toolAndFlags(lang, _state.value).second.split(Regex("\\s+"))
                    .filter { it.isNotEmpty() && !it.startsWith("-Wl,") && !it.startsWith("-l") }
            } ?: emptyList()
        val initOpts = config.initializationOptions.trim()
        if (preset == LspPreset.PYLSP_PYRIGHT) {
            val pylspOpts = defaultInitOptions(key, "pylsp")
            val pyrightOpts = defaultInitOptions(key, "pyright")
            return listOf(
                LspServerSpec(
                    key = "$key#pylsp", command = LspPreset.PYLSP.command, binary = LspPreset.PYLSP.binary,
                    installCommand = LspPreset.PYLSP.installCommand, uninstallCommand = LspPreset.PYLSP.uninstallCommand,
                    requiredPaths = LspPreset.PYLSP.requiredPaths, fallbackFlags = fallbackFlags,
                    initializationOptions = pylspOpts, settingsSection = LspPreset.PYLSP.settingsSection,
                ),
                LspServerSpec(
                    key = "$key#pyright", command = LspPreset.PYRIGHT.command, binary = LspPreset.PYRIGHT.binary,
                    installCommand = LspPreset.PYRIGHT.installCommand, uninstallCommand = LspPreset.PYRIGHT.uninstallCommand,
                    fallbackFlags = fallbackFlags,
                    initializationOptions = pyrightOpts, settingsSection = LspPreset.PYRIGHT.settingsSection,
                ),
            )
        }
        return if (preset != null) {
            listOf(LspServerSpec(
                key = key,
                command = preset.command,
                binary = preset.binary,
                installCommand = preset.installCommand,
                uninstallCommand = preset.uninstallCommand,
                requiredPaths = preset.requiredPaths,
                fallbackFlags = fallbackFlags,
                initializationOptions = initOpts,
                settingsSection = preset.settingsSection,
            ))
        } else {
            val command = config.command.trim()
            if (command.isEmpty()) return emptyList()
            listOf(LspServerSpec(
                key = key,
                command = command,
                binary = command.substringBefore(' '),
                installCommand = config.installCommand.trim(),
                uninstallCommand = config.uninstallCommand.trim(),
                fallbackFlags = fallbackFlags,
                initializationOptions = initOpts,
            ))
        }
    }

    fun setLspEnabled(key: String, enabled: Boolean) {
        val alreadyInstalled = _state.value.lspInstallStates[key] == LspInstallState.INSTALLED
        if (enabled && alreadyInstalled) {
            _state.update { s ->
                val current = s.lspConfigs[key] ?: LspConfig(
                    preset = lspPresetsFor(key).firstOrNull()?.id ?: LspPreset.CUSTOM,
                    initializationOptions = defaultInitOptions(key, lspPresetsFor(key).firstOrNull()?.id ?: LspPreset.CUSTOM),
                )
                s.copy(lspConfigs = s.lspConfigs + (key to current.copy(enabled = true)))
            }
            viewModelScope.launch(Dispatchers.IO) {
                for (target in activeLspTargets(_state.value)) {
                    try { lsp.sync(target.spec, target.root, target.uri, target.languageId, target.text) }
                    catch (_: Exception) {}
                }
            }
            persistState()
            return
        }
        updateLspConfig(key) { it.copy(enabled = enabled) }
        if (enabled) {
            val presets = lspPresetsFor(key)
            val alreadyConfigured = _state.value.lspConfigs[key]?.preset?.let { it.isNotBlank() && it != LspPreset.CUSTOM } == true
            if (presets.isNotEmpty() && key !in _state.value.lspSuggestDismissed && !alreadyConfigured) {
                _state.update { it.copy(lspSuggestKey = key) }
            } else {
                checkLspInstalled(key, askToInstall = key !in _state.value.lspSuggestDismissed)
            }
        }
    }

    fun setLspPreset(key: String, presetId: String) {
        updateLspConfig(key) { it.copy(preset = presetId) }
        checkLspInstalled(key, askToInstall = true)
    }

    fun setLspCustomCommands(key: String, command: String, installCommand: String, uninstallCommand: String) {
        updateLspConfig(key) { it.copy(command = command, installCommand = installCommand, uninstallCommand = uninstallCommand) }
        checkLspInstalled(key, askToInstall = false)
    }

    fun setLspInitOptions(key: String, json: String) {
        updateLspConfig(key) { it.copy(initializationOptions = json) }
    }

    private fun updateLspConfig(key: String, change: (LspConfig) -> LspConfig) {
        _state.update { s ->
            val defaultPreset = lspPresetsFor(key).firstOrNull()?.id ?: LspPreset.CUSTOM
            val current = s.lspConfigs[key] ?: LspConfig(
                preset = defaultPreset,
                initializationOptions = defaultInitOptions(key, defaultPreset),
            )
            s.copy(lspConfigs = s.lspConfigs + (key to change(current)))
        }
        // Any change restarts the server on next use (or stops it for good if disabled).
        viewModelScope.launch(Dispatchers.IO) { lsp.stop(key) }
    }

    /** Refreshes a language's install state; optionally asks to install when missing. */
    fun checkLspInstalled(key: String, askToInstall: Boolean = false) {
        val busy = _state.value.lspInstallStates[key]
        if (busy == LspInstallState.INSTALLING || busy == LspInstallState.REMOVING) return
        viewModelScope.launch(Dispatchers.IO) {
            val specs = lspServersFor(key)
            val installed = specs.isNotEmpty() && linuxManager.isInstalled() && specs.all { isLspComplete(it) }
            val newState = if (installed) LspInstallState.INSTALLED else LspInstallState.NOT_INSTALLED
            _state.update { s ->
                val ask = askToInstall && !installed && specs.isNotEmpty() && s.lspConfigs[key]?.enabled == true
                s.copy(
                    lspInstallStates = s.lspInstallStates + (key to newState),
                    lspInstallRequest = if (ask) key else s.lspInstallRequest,
                )
            }
        }
    }

    /** The server binary and everything it needs (e.g. pylsp's pyflakes plugin) are present. */
    private fun isLspComplete(spec: LspServerSpec): Boolean =
        linuxManager.isToolInstalled(spec.binary) && spec.requiredPaths.all { linuxManager.isToolInstalled(it) }

    fun dismissLspInstallRequest() {
        val key = _state.value.lspInstallRequest
        _state.update { it.copy(lspInstallRequest = null) }
        if (key != null && _state.value.lspInstallStates[key] != LspInstallState.INSTALLED) {
            _state.update { s ->
                s.copy(lspConfigs = s.lspConfigs + (key to (s.lspConfigs[key] ?: LspConfig()).copy(enabled = false)))
            }
            persistState()
        }
    }


    fun acceptLspSuggestion() {
        val key = _state.value.lspSuggestKey ?: return
        _state.update { it.copy(lspSuggestKey = null, lspSuggestDismissed = it.lspSuggestDismissed + key) }
        val presets = lspPresetsFor(key)
        val presetId = presets.firstOrNull()?.id ?: return
        val initOpts = defaultInitOptions(key, presetId)
        updateLspConfig(key) { it.copy(preset = presetId, initializationOptions = initOpts) }
        checkLspInstalled(key, askToInstall = true)
    }

    private fun resolveLanguageKey(key: String): String {
        if (!key.startsWith("custom:")) return key
        val name = key.removePrefix("custom:")
        return Language.entries.find { it.displayName.equals(name, ignoreCase = true) }?.name ?: key
    }

    fun defaultInitOptions(key: String, presetId: String = ""): String = when (resolveLanguageKey(key)) {
        "GO" -> """
{
  "build.env": {
    "CGO_ENABLED": "0"
  },
  "formatting.gofumpt": true,
  "ui.completion.usePlaceholders": true,
  "ui.completion.completeFunctionCalls": true,
  "ui.diagnostic.staticcheck": true,
  "ui.diagnostic.vulncheck": "Imports",
  "ui.diagnostic.diagnosticsTrigger": "Edit",
  "ui.diagnostic.analyses": {
    "appends": true, "assign": true, "atomic": true, "bools": true,
    "buildtag": true, "composites": true, "copylocks": true, "defers": true,
    "directive": true, "embed": true, "errorsas": true, "fieldalignment": true,
    "httpresponse": true, "ifaceassert": true, "infertypeargs": true,
    "loopclosure": true, "lostcancel": true, "nilfunc": true, "nilness": true,
    "nonewvars": true, "noresultvalues": true, "printf": true, "shadow": true,
    "shift": true, "slog": true, "sortslice": true, "stdmethods": true,
    "stdversion": true, "stringintconv": true, "structtag": true,
    "testinggoroutine": true, "tests": true, "timeformat": true,
    "unmarshal": true, "unreachable": true, "unsafeptr": true,
    "unusedparams": true, "unusedresult": true, "unusedwrite": true,
    "useany": true
  },
  "ui.inlayhint.hints": {
    "assignVariableTypes": true, "compositeLiteralFields": true,
    "compositeLiteralTypes": true, "constantValues": true,
    "functionTypeParameters": true, "parameterNames": true,
    "rangeVariableTypes": true
  }
}
            """.trimIndent().trim()
        "C", "CPP" -> """
{
  "fallbackFlags": [],
  "checkUpdates": false
}
            """.trimIndent().trim()
        "PYTHON" -> when (presetId) {
            "pylsp" -> """
{
  "plugins": {
    "pyflakes": { "enabled": true },
    "pycodestyle": { "enabled": true, "maxLineLength": 120 }
  }
}
            """.trimIndent().trim()
            "pylsp+pyright" -> """
{
  "pylsp": { "plugins": { "pyflakes": { "enabled": true } } },
  "analysis": { "typeCheckingMode": "standard" }
}
            """.trimIndent().trim()
            "ruff" -> """
{
  "lineLength": 120,
  "lint": { "select": ["E", "F", "W", "I", "N", "UP"] }
}
            """.trimIndent().trim()
            else -> """
{
  "analysis": {
    "autoSearchPaths": true,
    "useLibraryCodeForTypes": true,
    "diagnosticMode": "openFilesOnly",
    "typeCheckingMode": "standard"
  }
}
            """.trimIndent().trim()
        }
        "JAVASCRIPT" -> """
{
  "suggest": {
    "autoImports": true,
    "completeFunctionCalls": true
  },
  "inlayHints": {
    "parameterNames": { "enabled": "all" },
    "variableTypes": { "enabled": true },
    "functionLikeReturnTypes": { "enabled": true }
  }
}
            """.trimIndent().trim()
        "RUST" -> """
{
  "checkOnSave": true,
  "check": { "command": "clippy" },
  "diagnostics": { "enable": true },
  "completion": {
    "autoimport": { "enable": true },
    "postfix": { "enable": true }
  },
  "inlayHints": {
    "parameterHints": { "enable": true },
    "typeHints": { "enable": true },
    "chainingHints": { "enable": true }
  }
}
            """.trimIndent().trim()
        else -> ""
    }

    fun dismissLspSuggestion() {
        val key = _state.value.lspSuggestKey ?: return
        _state.update { it.copy(lspSuggestKey = null, lspSuggestDismissed = it.lspSuggestDismissed + key) }
        val specs = lspServersFor(key)
        if (specs.isEmpty()) {
            _state.update { s ->
                s.copy(lspConfigs = s.lspConfigs + (key to (s.lspConfigs[key] ?: LspConfig()).copy(enabled = false)))
            }
        } else {
            checkLspInstalled(key, askToInstall = true)
        }
        persistState()
    }

    fun requestLspRemoval(key: String) {
        _state.update { it.copy(lspRemoveRequest = key) }
    }

    fun dismissLspRemoveRequest() {
        _state.update { it.copy(lspRemoveRequest = null) }
    }

    /** Installs the language's server, showing the log in the active terminal tab. */
    fun installLsp(key: String) = runLspPackageCommand(key, remove = false)

    /** Removes the language's server (and turns its LSP off), log in the active terminal tab. */
    fun removeLsp(key: String) = runLspPackageCommand(key, remove = true)

    private fun runLspPackageCommand(key: String, remove: Boolean) {
        _state.update { it.copy(lspInstallRequest = null, lspRemoveRequest = null) }
        val specs = lspServersFor(key)
        if (specs.isEmpty() || _state.value.isSettingUp || !linuxManager.isInstalled()) return
        val busy = _state.value.lspInstallStates[key]
        if (busy == LspInstallState.INSTALLING || busy == LspInstallState.REMOVING) return
        val working = if (remove) LspInstallState.REMOVING else LspInstallState.INSTALLING
        _state.update { it.copy(lspInstallStates = it.lspInstallStates + (key to working)) }

        val logTab = _state.value.activeTerminalId.takeIf { terminals.contains(it) } ?: mainSessionId

        viewModelScope.launch(Dispatchers.IO) {
            var allOk = true
            for (spec in specs) {
                val command = if (remove) spec.uninstallCommand else spec.installCommand
                if (command.isBlank()) continue
                val title = strings.get(if (remove) R.string.term_lsp_removing else R.string.term_lsp_installing, spec.binary)
                appendTerminal(">>> $title\r\n>>> $command\r\n", logTab)
                InstallService.update(getApplication(), title)
                if (remove) lsp.stop(spec.key)
                val exitCode = try {
                    val process = linuxManager.startProotProcess(
                        command,
                        extraEnv = mapOf("DEBIAN_FRONTEND" to "noninteractive"),
                        mergeStderr = true,
                    )
                    lspProcesses += process
                    // A stalled download must not leave the server "installing" forever.
                    val watchdog = launch {
                        kotlinx.coroutines.delay(LSP_INSTALL_TIMEOUT_MS)
                        appendTerminal("\r\n>>> ${strings.get(R.string.term_lsp_timeout)}\r\n", logTab)
                        process.destroyForcibly()
                    }
                    try {
                        process.inputStream.reader(Charsets.UTF_8).use { reader ->
                            val buffer = CharArray(4096)
                            while (true) {
                                val n = reader.read(buffer)
                                if (n < 0) break
                                appendTerminal(String(buffer, 0, n).replace("\r\n", "\n").replace("\n", "\r\n"), logTab)
                            }
                        }
                        process.waitFor()
                    } finally {
                        watchdog.cancel()
                        lspProcesses -= process
                    }
                } catch (e: Exception) {
                    appendTerminal(">>> ${strings.get(R.string.term_error_generic, e.message ?: e.javaClass.simpleName)}\r\n", logTab)
                    -1
                }
                val present = linuxManager.isToolInstalled(spec.binary)
                val ok = exitCode == 0 && if (remove) !present else (present && isLspComplete(spec))
                val result = when {
                    remove && ok -> strings.get(R.string.term_lsp_removed, spec.binary)
                    remove -> strings.get(R.string.term_lsp_remove_failed, exitCode)
                    ok -> strings.get(R.string.term_lsp_installed, spec.binary)
                    else -> strings.get(R.string.term_lsp_install_failed, exitCode)
                }
                appendTerminal("\r\n>>> $result\r\n", logTab)
                if (!ok) allOk = false
            }
            val installed = allOk && !remove && specs.all { isLspComplete(it) }
            val newState = when {
                installed -> LspInstallState.INSTALLED
                remove && allOk -> LspInstallState.NOT_INSTALLED
                else -> LspInstallState.FAILED
            }
            _state.update { s ->
                s.copy(
                    lspInstallStates = s.lspInstallStates + (key to newState),
                    lspConfigs = if (remove && allOk) s.lspConfigs + (key to (s.lspConfigs[key] ?: LspConfig()).copy(enabled = false)) else s.lspConfigs,
                )
            }
            lsp.stop(key)
            for (target in activeLspTargets(_state.value)) {
                lsp.stop(target.spec.key)
                try { lsp.sync(target.spec, target.root, target.uri, target.languageId, target.text) }
                catch (_: Exception) {}
            }
        }
    }

    private data class LspSyncTarget(
        val spec: LspServerSpec,
        val root: String,
        val uri: String,
        val languageId: String,
        val text: String,
    )

    /** The servers to use for the active tab right now (may be more than one for combo presets). */
    private fun activeLspTargets(s: EditorUiState): List<LspSyncTarget> {
        if (s.isSettingUp) return emptyList()
        val tab = s.tabs.find { it.id == s.activeTabId } ?: return emptyList()
        val key = lspKeyFor(tab)
        val config = s.lspConfigs[key] ?: return emptyList()
        if (!config.enabled || s.lspInstallStates[key] != LspInstallState.INSTALLED) return emptyList()
        val specs = lspServersFor(key, config)
        if (specs.isEmpty()) return emptyList()
        val root = s.defaultProjectDir
        val uri = lspUriFor(tab)
        val langId = lspLanguageId(tab)
        val text = s.activeTextFieldValue.text
        return specs.map { LspSyncTarget(it, root, uri, langId, text) }
    }

    @OptIn(FlowPreview::class)
    private fun startLspSync() {
        // Install states of enabled servers, once Linux is ready.
        viewModelScope.launch {
            _state.map { it.isSettingUp }.distinctUntilChanged().collect { settingUp ->
                if (!settingUp && linuxManager.isInstalled()) {
                    _state.value.lspConfigs.filterValues { it.enabled }.keys.forEach { checkLspInstalled(it) }
                }
            }
        }
        // Keep the active document in sync with its servers (debounced while typing).
        viewModelScope.launch(Dispatchers.IO) {
            _state.map { activeLspTargets(it) }.distinctUntilChanged().debounce(300).collect { targets ->
                for (target in targets) {
                    try {
                        lsp.sync(target.spec, target.root, target.uri, target.languageId, target.text)
                    } catch (e: Exception) {
                        android.util.Log.w("LSP", "sync failed for ${target.spec.key}", e)
                    }
                }
            }
        }
        viewModelScope.launch {
            lsp.running.collect { running -> _state.update { it.copy(lspRunning = running) } }
        }
    }


    /** LSP completions at [offset] of the active document (empty when no server runs). */
    suspend fun lspCompletion(text: String, offset: Int): List<LspCompletion> {
        val s = _state.value
        val targets = activeLspTargets(s)
        val target = targets.firstOrNull { it.spec.key in s.lspRunning } ?: return emptyList()
        return withContext(Dispatchers.IO) {
            lsp.completion(target.spec.key, target.uri, target.languageId, text, offset)
        }
    }

    fun lspTriggerCharacters(): Set<String> {
        val s = _state.value
        val targets = activeLspTargets(s)
        return targets.flatMap { lsp.triggerCharacters(it.spec.key) }.toSet()
    }

    // One JSON shape for the session (ui_state) and the profiles, written and read here only.
    private fun languageFlagsToJson(f: LanguageFlags) = JSONObject()
        .put("c", f.c).put("cpp", f.cpp).put("rust", f.rust)
        .put("go", f.go).put("javascript", f.javascript).put("python", f.python)

    private fun languageFlagsFromJson(o: JSONObject?): LanguageFlags? {
        if (o == null) return null
        val d = LanguageFlags()
        return LanguageFlags(
            c = o.optString("c", d.c), cpp = o.optString("cpp", d.cpp), rust = o.optString("rust", d.rust),
            go = o.optString("go", d.go), javascript = o.optString("javascript", d.javascript), python = o.optString("python", d.python),
        )
    }

    private fun toolConfigsToJson(configs: Map<String, LanguageToolConfig>) = JSONObject().apply {
        configs.forEach { (name, cfg) ->
            put(name, JSONObject().put("tool", cfg.tool).put("extension", cfg.extension).put("flags", cfg.flags).put("execute", cfg.execute))
        }
    }

    private fun toolConfigsFromJson(o: JSONObject?): Map<String, LanguageToolConfig> {
        if (o == null) return emptyMap()
        val out = mutableMapOf<String, LanguageToolConfig>()
        o.keys().forEach { key ->
            val c = o.optJSONObject(key) ?: return@forEach
            out[key] = LanguageToolConfig(
                tool = c.optString("tool", ""), extension = c.optString("extension", ""),
                flags = c.optString("flags", ""), execute = c.optBoolean("execute", true),
            )
        }
        return out
    }

    private fun lspConfigsToJson(configs: Map<String, LspConfig>) = JSONObject().apply {
        configs.forEach { (key, cfg) ->
            put(key, JSONObject()
                .put("enabled", cfg.enabled)
                .put("preset", cfg.preset)
                .put("command", cfg.command)
                .put("installCommand", cfg.installCommand)
                .put("uninstallCommand", cfg.uninstallCommand)
                .put("initializationOptions", cfg.initializationOptions))
        }
    }

    private fun lspConfigsFromJson(obj: JSONObject?): Map<String, LspConfig> {
        if (obj == null) return emptyMap()
        val result = mutableMapOf<String, LspConfig>()
        obj.keys().forEach { key ->
            val c = obj.optJSONObject(key) ?: return@forEach
            result[key] = LspConfig(
                enabled = c.optBoolean("enabled", false),
                preset = c.optString("preset", ""),
                command = c.optString("command", ""),
                installCommand = c.optString("installCommand", ""),
                uninstallCommand = c.optString("uninstallCommand", ""),
                initializationOptions = c.optString("initializationOptions", ""),
            )
        }
        return result
    }

}

private fun jsonNames(arr: JSONArray): List<String> = List(arr.length()) { arr.getString(it) }

/** Rounds a slider value to its step (e.g. 0.97999 -> 0.98), so float error never shows. */
internal fun snap(v: Float, step: Float): Float = kotlin.math.round(v / step) * step
