package com.slayereditor.app.policy

import com.slayereditor.app.testing.Sources
import com.slayereditor.app.testing.pending
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Rules read from the code itself, for problems a JVM test cannot run (Compose UI,
 * the IME, the activity) or that keep coming back. Each pending() names the review
 * finding; when it is fixed, the check turns into a guard against the problem returning.
 */
class CodePolicyTest {
    private fun code(path: String) = Sources.stripComments(Sources.kt(path))

    /** The text of the call starting at the first [start] in [text], up to its closing parenthesis. */
    private fun callBlock(text: String, start: String): String {
        val from = text.indexOf(start)
        require(from >= 0) { "no $start" }
        var depth = 0
        for (i in from until text.length) {
            when (text[i]) {
                '(' -> depth++
                ')' -> if (--depth == 0) return text.substring(from, i + 1)
            }
        }
        return text.substring(from)
    }

    // ── Screen keyboard lock ──

    /** Text fields the lock does not cover yet (finding M1); the list may only shrink. */
    private val unlockedFieldFiles = emptySet<String>()

    private fun rawTextFields() = Sources.grep(Regex("""\b(BasicTextField|OutlinedTextField|TextField)\("""))
        .filterNot { it.file == "LockableTextField.kt" || it.file == "CodeEditor.kt" } // both handle the lock themselves

    @Test
    fun noNewTextFieldIgnoresTheKeyboardLock() {
        val extra = rawTextFields().filter { it.file !in unlockedFieldFiles }
        assertTrue("use LockableOutlinedTextField (or handle LocalScreenKeyboardLocked):\n${extra.joinToString("\n")}", extra.isEmpty())
    }

    @Test
    fun everyTextFieldHonorsTheKeyboardLock() {
        val raw = rawTextFields()
        assertTrue(raw.joinToString("\n"), raw.isEmpty())
    }

    @Test
    fun theDeadKeyboardSuppressionTricksAreGone() {
        val utils = code("ui/editor/ToolbarUtils.kt")
        assertTrue("LocalTextInputService provides ...", !utils.contains("LocalTextInputService provides"))
        assertTrue("setShowSoftInputOnFocus by reflection", !utils.contains("\"setShowSoftInputOnFocus\""))
        assertTrue("EditorTabBar's hideKeyboard parameter is never used", !code("ui/editor/EditorTabBar.kt").contains("hideKeyboard: Boolean"))
        val expandTabsCalls = Sources.grep(Regex("""\bexpandTabs\(""")).filterNot { "fun expandTabs" in it.text }
        assertTrue("Indentation.expandTabs is unused", expandTabsCalls.isNotEmpty() || !code("ui/editor/Indentation.kt").contains("fun expandTabs("))
    }

    @Test
    fun theLockedFieldDoesNotWriteStateWhileComposing() {
        val lockable = code("ui/editor/LockableTextField.kt")
        assertTrue(!Regex("""if \(field\.text != value\) \{\s*field = """).containsMatchIn(lockable))
    }

    @Test
    fun fastKeysEditTheTextTheLastKeyProduced() {
        // A physical keyboard (or adb input text) sends keys faster than Compose recomposes:
        // a key handler that reads the composed value drops the keys typed in between
        // ("abcdefghij0123456789" became "eij23459" in 4.0.4 before this fix).
        val editor = code("ui/editor/CodeEditor.kt")
        val keys = editor.substringAfter(".onPreviewKeyEvent { keyEvent ->").substringBefore(".pointerInput(isKeyboardEnabled)")
        assertTrue("the editor's key handler reads the composed value", !Regex("""\bvalue\.(text|selection|copy)""").containsMatchIn(keys))
        assertTrue("val cur = live.current" in keys)
        val handle = editor.substringAfter("val handleValueChange").substringBefore("val keyboardController")
        assertTrue("handleValueChange compares with the composed value", !Regex("""\bvalue\.(text|selection)""").containsMatchIn(handle))
        assertTrue("handleValueChange must emit through the live value", !handle.contains("onValueChange("))
        val lockable = code("ui/editor/LockableTextField.kt")
        assertTrue("locked fields must hand the keys the live text", "field.live()" in lockable && "field.value(value), event.key" !in lockable)
    }

    @Test
    fun tapsAndCompletionsAlsoStartFromTheLiveText() {
        // The keys use the live value (above); a tap, a drag or a picked completion that lands
        // in the same frame as fast typing still builds on the composed one and drops those keys.
        val editor = code("ui/editor/CodeEditor.kt")
        val accept = editor.substringAfter("fun acceptCompletion").substringBefore("val handleValueChange")
        val gestures = editor.substringAfter("detectTapGestures { offset ->").substringBefore("if (!isKeyboardEnabled && isFocused")
        assertTrue("acceptCompletion uses the composed value", !Regex("""\bvalue\.(text|copy)""").containsMatchIn(accept))
        assertTrue("a tap or drag uses the composed value", !Regex("""(handleValueChange|currentHandleValueChange)\((value|v|currentValue)\.copy""").containsMatchIn(gestures) &&
            !gestures.contains("currentValue.let"))
    }

    @Test
    fun nothingCanOpenTheKeyboardPastTheLock() {
        // TerminalWebView.showKeyboard() is unused, but it would open the keyboard whatever
        // the lock says: no showSoftInput() may exist outside a lock check.
        val calls = Sources.grep(Regex("""\.showSoftInput\("""))
        assertTrue(calls.joinToString("\n"), calls.isEmpty())
    }

    // ── Compose UI behavior ──

    @Test
    fun settingsSlidersDoNotDrawAForestOfTicks() {
        val steps = Regex("""steps\s*=\s*(\d+)""").findAll(code("ui/settings/SettingsSheet.kt")).map { it.groupValues[1].toInt() }.toList()
        assertTrue(steps.isNotEmpty())
        assertTrue("steps $steps (hide the ticks or use fewer steps)", steps.all { it <= 20 })
    }

    @Test
    fun tabsCanBeDraggedAcrossSeveralPositions() {
        val bar = code("ui/editor/EditorTabBar.kt")
        assertTrue("tabs.forEach... without key(tab.id)", Regex("""key\(tab\.id\)""").containsMatchIn(bar))
        assertTrue("pointerInput(tab.id, tabs.size) captures the list of that moment", !bar.contains("pointerInput(tab.id, tabs.size)"))
    }

    @Test
    fun theFileTreeIsReReadWhenTheDrawerOpens() {
        val call = callBlock(code("ui/SlayerEditorApp.kt"), "FileTreeDrawer(")
        val refresh = call.lines().first { "refreshKey" in it }
        assertTrue(refresh, refresh.contains("drawer", ignoreCase = true))
    }

    @Test
    fun lineNumbersFollowWrappedLines() {
        val call = callBlock(code("ui/editor/CodeEditor.kt"), "LineNumbers(")
        assertTrue("LineNumbers needs the text layout to place each number", call.contains("textLayout") || call.contains("layout"))
    }

    @Test
    fun customButtonsAreReachableWithTalkBackAndTheKeyboard() {
        for (file in listOf("ui/toolbar/EditorToolbar.kt", "ui/terminal/TerminalPanel.kt", "ui/editor/FindReplaceBar.kt", "ui/editor/EditorTabBar.kt")) {
            val text = code(file)
            assertTrue("$file: no Role.Button / clickable on its custom buttons", text.contains("Role.Button") || !text.contains("detectTapGestures("))
        }
        assertTrue("the tab actions (close, menu) have no description", !code("ui/editor/EditorTabBar.kt").contains("Icon(icon, null"))
    }

    @Test
    fun theEditorIsNotAPasswordField() {
        assertTrue(!code("ui/editor/CodeEditor.kt").contains("KeyboardType.Password"))
    }

    @Test
    fun ctrlArrowsJumpByWordInTheEditor() {
        val editor = code("ui/editor/CodeEditor.kt")
        val left = editor.substringAfter("Key.DirectionLeft ->").substringBefore("Key.DirectionRight")
        assertTrue(left, left.contains("CtrlPressed") && left.contains("selection.min"))
    }

    // ── Persistence, start-up and crashes ──

    @Test
    fun everyPreferenceFileIsTheOneTheAppWrites() {
        val names = Regex("""getSharedPreferences\("([^"]+)"""").let { re ->
            Sources.kotlin.flatMap { (_, t) -> re.findAll(t).map { it.groupValues[1] } }.toSet() +
                setOf(Regex("""PREFS = "([^"]+)"""").find(code("CrashGuard.kt"))!!.groupValues[1])
        }
        assertEquals(setOf("slayer_editor", "slayer_health"), names)
    }

    @Test
    fun whatInitUsesIsDeclaredBeforeInit() {
        // Kotlin runs property initializers in declaration order: one declared below init
        // is still null while init (and what it starts) runs. So: nothing below init.
        val vm = Sources.kt("ui/EditorViewModel.kt").lines()
        val init = vm.indexOfFirst { it.trim() == "init {" }
        val late = vm.withIndex().drop(init)
            .filter { (_, l) -> Regex("""^    (private |internal |protected )?(val|var) \w+[^=]*=""").containsMatchIn(l) }
            .map { (i, l) -> "line ${i + 1}: ${l.trim()}" }
        assertTrue("declared after init (line ${init + 1}):\n" + late.joinToString("\n"), late.isEmpty())
    }

    @Test
    fun savingIsAtomic() {
        val codec = code("engine/TextCodec.kt")
        val write = codec.substringAfter("fun write(")
        assertTrue("write through a temporary file and a rename", !write.contains("file.writeBytes("))
    }

    @Test
    fun sharingCodeNeverSendsAnUnboundedIntent() {
        val share = code("ui/EditorViewModel.kt").substringAfter("fun shareCode()").substringBefore("fun shareFile(")
        assertTrue(share, !share.contains("putExtra(Intent.EXTRA_TEXT, st.activeTextFieldValue.text)"))
    }

    @Test
    fun linksInAboutSurviveADeviceWithoutBrowser() {
        val about = code("ui/about/AboutSheet.kt")
        val opens = Regex("""context\.startActivity\(intent\)""").findAll(about).count()
        val guarded = Regex("""try\s*\{[^}]*context\.startActivity\(intent\)""").findAll(about).count()
        assertEquals(opens, guarded)
    }

    @Test
    fun deletingNeverFollowsSymlinks() {
        val uses = Sources.grep(Regex("""\.deleteRecursively\(\)"""))
        // Allowed: the app's own cache folder for shared zips (it never holds links).
        val unexpected = uses.filterNot { it.file == "EditorViewModel.kt" && "deleteRecursively() // only the latest archive" in it.text }
            .filterNot { it.file == "EditorViewModel.kt" && "oldDir.deleteRecursively()" in it.text } // legacy, see below
        assertTrue("use FileOps.deleteTreeNoFollow:\n${unexpected.joinToString("\n")}", unexpected.isEmpty())
        assertTrue("copyRecursively follows links", Sources.grep(Regex("""\.copyRecursively\(""")).isEmpty())
    }

    @Test
    fun theOldProjectMigrationKeepsSubfolders() {
        assertTrue(!code("ui/EditorViewModel.kt").contains("oldDir.deleteRecursively()"))
    }

    @Test
    fun namesTypedInSaveAsAreValidated() {
        assertTrue(code("ui/dialogs/SaveAsDialog.kt").contains("isValidName"))
    }

    // ── Terminal ──

    @Test
    fun commandsAreOnlyTypedAtThePrompt() {
        val vm = code("ui/EditorViewModel.kt")
        assertTrue("check the terminal's foreground job before typing", vm.contains("foregroundGroup()") && vm.substringAfter("fun run()").substringBefore("fun stop()").contains("foreground", ignoreCase = true))
        assertTrue("Clear types 'clear' into whatever runs", !vm.contains("session.write(\"clear\\n\")"))
    }

    @Test
    fun keystrokesReachTheShellInOrder() {
        val input = code("ui/EditorViewModel.kt").substringAfter("fun onTerminalInput(").substringBefore("fun onTerminalResize(")
        assertTrue(input, !input.contains("viewModelScope.launch { session.write(text) }"))
    }

    @Test
    fun closedTerminalTabsLeaveNothingRunning() {
        val vm = code("ui/EditorViewModel.kt")
        val open = vm.substringAfter("private fun openTerminalSession(").substringBefore("fun newTerminalTab(")
        assertTrue(open, Regex("""val \w+ = viewModelScope\.launch|Job\b|\.cancel\(""").containsMatchIn(open))
    }

    @Test
    fun aPtyReadOfZeroEndsTheSession() {
        val term = code("engine/TerminalManager.kt")
        assertTrue(term.contains("n <= 0") || term.contains("n == 0"))
    }

    @Test
    fun physicalKeyboardKeysAllReachTheShellWhenLocked() {
        val esc = "\u001B"
        fun seq(code: Int, ctrl: Boolean = false, alt: Boolean = false, shift: Boolean = false, char: Int = 0) =
            com.slayereditor.app.ui.terminal.terminalSequence(code, ctrl, alt, shift, char, char)
        assertEquals("$esc[Z", seq(android.view.KeyEvent.KEYCODE_TAB, shift = true))
        assertEquals("$esc[1;5C", seq(android.view.KeyEvent.KEYCODE_DPAD_RIGHT, ctrl = true))
        assertEquals("$esc[1;2D", seq(android.view.KeyEvent.KEYCODE_DPAD_LEFT, shift = true))
        assertEquals("${esc}OP", seq(android.view.KeyEvent.KEYCODE_F1))
        assertEquals("$esc[24~", seq(android.view.KeyEvent.KEYCODE_F12))
        assertEquals("\u0003", seq(android.view.KeyEvent.KEYCODE_C, ctrl = true, char = 'c'.code))
        assertEquals(esc + "x", seq(android.view.KeyEvent.KEYCODE_X, alt = true, char = 'x'.code))
        assertEquals(esc + "\u007F", seq(android.view.KeyEvent.KEYCODE_DEL, alt = true))
        assertEquals(null, seq(android.view.KeyEvent.KEYCODE_A, char = 'a'.code))
    }

    @Test
    fun nothingPollsForeverWhileTheAppIsIdle() {
        val left = buildList {
            if (code("ui/terminal/TerminalPanel.kt").contains("delay(16)")) add("TerminalPanel flusher: delay(16)")
            if (code("ui/EditorViewModel.kt").contains("kotlinx.coroutines.delay(2_000)")) add("watchInstalls: delay(2_000)")
            if (code("CrashGuard.kt").contains("Thread.sleep(1_000)")) add("CrashGuard watchdog: sleep(1_000) while invisible")
        }
        assertTrue(left.joinToString("; "), left.isEmpty())
    }

    @Test
    fun theTerminalPageDoesNotRefocusOnEveryChunk() {
        val page = java.io.File(Sources.assets, "terminal.html").readText()
        val write = page.substringAfter("function writeOutput(").substringBefore("function clearTerminal(")
        assertTrue(write, !write.contains(".focus()"))
    }

    // ── Settings and texts ──

    @Test
    fun resettingTheLinuxConfigsAsksFirst() {
        val settings = code("ui/settings/SettingsSheet.kt")
        assertTrue(!settings.contains("onClick = onResetLinuxConfigs,"))
    }

    @Test
    fun newlyInstalledFontsShowUp() {
        val calls = Sources.grep(Regex("""\bclearFontCache\(\)""")).filterNot { "fun clearFontCache" in it.text }
        assertTrue(calls.isNotEmpty())
    }

    @Test
    fun progressMessagesAreTranslated() {
        val english = Sources.grep(Regex("""onProgress\(">>> [A-Z][a-z]"""))
        assertTrue(english.joinToString("\n"), english.isEmpty())
    }

    @Test
    fun deprecatedImeAndGestureApisAreGone() {
        val used = listOf("toggleSoftInput(", "SHOW_FORCED", "SHOW_IMPLICIT", "rememberTransformableState { zoomChange, _, _", "Icons.Default.KeyboardArrowLeft", "Icons.Default.KeyboardArrowRight")
            .filter { api -> Sources.grep(Regex(Regex.escape(api))).isNotEmpty() }
        assertTrue(used.toString(), used.isEmpty())
    }

    // ── Third review (2026-11-29) ──

    @Test
    fun fontsAreReadOffTheMainThread() {
        // A walk of Debian's font folders and the font files: never while composing.
        for (screen in listOf("ui/SlayerEditorApp.kt", "ui/settings/SettingsSheet.kt")) {
            val text = code(screen)
            for (call in Regex("""\b(scanSystemFonts|fontFamilyFromName)\(""").findAll(text)) {
                val before = text.substring(maxOf(0, call.range.first - 300), call.range.first)
                assertTrue("$screen reads fonts outside withContext(Dispatchers.IO): ...${text.substring(call.range.first, call.range.first + 40)}",
                    before.contains("withContext(kotlinx.coroutines.Dispatchers.IO)"))
            }
        }
        // Opening Settings reads the list again but keeps the fonts already loaded.
        assertTrue(!Regex("""cache\.clear\(\)""").containsMatchIn(code("ui/theme/Fonts.kt").substringAfter("fun clearFontCache").substringBefore("fun ")))
    }

    @Test
    fun lineNumbersSitOnTheBaselineOfTheirLine() {
        // Drawn from the top of the row, every number but the first was higher than its text.
        val gutter = code("ui/editor/LineNumbers.kt")
        assertTrue("getLineBaseline(row)" in gutter)
        assertTrue("both the number and the fold marker", Regex("""baseline - \w+\.firstBaseline""").findAll(gutter).count() == 2)
        assertTrue("getLineTop(" !in gutter)
    }

    @Test
    fun theGutterKeepsEveryLabelItDrawsMeasured() {
        val gutter = code("ui/editor/LineNumbers.kt")
        assertTrue("rememberTextMeasurer(cacheSize = GUTTER_MEASURE_CACHE)" in gutter)
        val size = Regex("""GUTTER_MEASURE_CACHE = (\d+)""").find(gutter)!!.groupValues[1].toInt()
        assertTrue("a screenful of numbers in each color: $size", size >= 256)
    }

    @Test
    fun theTerminalRedoesTheLockOnlyWhenItChanges() {
        // update{} runs on every recomposition (each line of an install's status).
        val panel = code("ui/terminal/TerminalPanel.kt")
        val update = panel.substringAfter("update = { webView ->").substringBefore("modifier = Modifier")
        assertTrue("no page script from update{}", "evaluateJavascript" !in update)
        assertTrue("the input restarts only when the lock changes", "restartInput" !in update || Regex("""if \(isScreenKeyboardLocked && \(lockChanged""").containsMatchIn(update))
    }

    @Test
    fun sharingAFolderKeepsATextBeingShared() {
        val vm = code("ui/EditorViewModel.kt")
        assertTrue("each kind of share has its own folder", "sharedDir(\"text\")" in vm && "sharedDir(\"zips\")" in vm)
        assertTrue("nothing wipes all of cache/shared", !Regex(""""shared"\)\.apply \{\s*deleteRecursively""").containsMatchIn(vm))
    }

    @Test
    fun formattingAndOpeningFollowLinksInsideDebian() {
        val vm = code("ui/EditorViewModel.kt")
        assertTrue("the formatter reads back where the save wrote", "val hostFile = hostFileOf(filePath)" in vm)
        assertTrue("a file opens the way a save writes it", "prootPathOf(f)?.let(::hostFileOf)?.let(::loadForEditing)" in vm)
    }

    @Test
    fun openFilesAreWrittenThroughOneDoor() {
        // saveTab compares the file with what the tab knows first. Any other writer would
        // bring back the silent overwrite of a file changed in the terminal.
        val vm = code("ui/EditorViewModel.kt")
        val calls = Regex("""\bwriteTabToDisk\(""").findAll(vm).count()
        assertTrue("writeTabToDisk is called outside saveTab", calls == 2 && "DiskSync.Same -> writeTabToDisk(tabId)" in vm)
        val writes = Regex("""\bTextCodec\.write\(""").findAll(vm).count()
        assertTrue("only a save and the recovery copy (a new folder) write a tab's text", writes == 2)
    }

    @Test
    fun aHeadersLanguageIsNotWorkedOutOnEveryKey() {
        val vm = code("ui/EditorViewModel.kt")
        val header = vm.substringAfter("private fun headerLanguageOf").substringBefore("fun lspPresetsFor")
        assertTrue("the folder is listed again only when it changed", "lastModified()" in header && "headerLanguages[dir]" in header)
    }

    @Test
    fun theInterfaceLanguageFollowsTheViewModel() {
        // Settings, a profile and Reset all change state.appLanguage; the app applies it.
        val app = code("ui/SlayerEditorApp.kt")
        assertTrue(Regex("""LaunchedEffect\(state\.appLanguage\)[\s\S]{0,400}setApplicationLocales""").containsMatchIn(app))
        assertTrue("one place applies the language", Regex("""setApplicationLocales""").findAll(app).count() == 1)
    }

    // ── Fourth review (2026-12-24): the two crashes of 4.0.7 in Play Console ──

    @Test
    fun nothingOverTheTextTakesItsSizeAsConstraints() {
        // The editor's text is as large as the file: see CoverText.kt.
        val hits = Sources.grep(Regex("""matchParentSize\(|Constraints\.fixed""")) { "/ui/editor/" in it }
        assertTrue(hits.joinToString("\n"), hits.isEmpty())
    }

    @Test
    fun theCrashGuardWritesOnlyThroughTheFailureLog() {
        // Its watchdog thread has nothing to catch an I/O error; FailureLog never throws.
        val guard = code("CrashGuard.kt")
        assertTrue(!Regex("""writeText|writeBytes|FileOutputStream|\.edit""").containsMatchIn(guard))
        assertTrue("failures.record(\"hang\")" in guard && "failures.record(\"crash\")" in guard)
    }

    @Test
    fun everyCopyCanFailWithoutClosingTheApp() {
        val hits = Sources.grep(Regex("""setPrimaryClip\(""")).filterNot { it.file == "Clipboard.kt" }
        assertTrue("use copyText():\n${hits.joinToString("\n")}", hits.isEmpty())
    }

    @Test
    fun theTerminalSurvivesTheDeathOfItsPagesProcess() {
        // Without this callback Android kills the app together with the WebView's process
        // (seen in the emulator: "wasn't handed by all associated webviews, killing application").
        val gone = code("ui/terminal/TerminalPanel.kt").substringAfter("override fun onRenderProcessGone(", "").substringBefore("override fun")
        assertTrue(gone, "onRendererGone()" in gone && "return true" in gone)
        assertTrue("a new panel replaces the dead one", "key(terminalGeneration)" in code("ui/SlayerEditorApp.kt"))
    }
}
