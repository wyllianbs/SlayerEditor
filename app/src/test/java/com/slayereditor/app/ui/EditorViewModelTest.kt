package com.slayereditor.app.ui

import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.viewModelScope
import com.slayereditor.app.CrashGuard
import com.slayereditor.app.InstallService
import com.slayereditor.app.R
import com.slayereditor.app.data.DockPosition
import com.slayereditor.app.data.Language
import com.slayereditor.app.data.ToolbarItem
import com.slayereditor.app.engine.lsp.LspInstallState
import com.slayereditor.app.testing.Fakes
import com.slayereditor.app.testing.Privates
import com.slayereditor.app.testing.Shell
import com.slayereditor.app.ui.theme.ThemePreset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.rules.TemporaryFolder
import org.mockito.ArgumentMatchers.any
import org.mockito.Mockito
import java.io.File
import java.util.Collections

/**
 * The real view model on a fake Android environment (temporary storage, in-memory
 * preferences, no system services, Debian marked as installed so nothing is downloaded).
 * IO work runs on real threads; an exception that would crash the app is caught by the
 * default uncaught-exception handler installed here.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class EditorViewModelTest {
    // A hung tool or pipe fails the test instead of blocking the build.
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    @get:Rule val tmp = TemporaryFolder()

    private val vms = mutableListOf<EditorViewModel>()
    private val uncaught: MutableList<Throwable> = Collections.synchronizedList(mutableListOf())
    private var previousHandler: Thread.UncaughtExceptionHandler? = null

    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
        previousHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { _, e -> uncaught += e }
        CrashGuard.takeRecoveryLevel() // global object: start every test clean
    }

    @After
    fun tearDown() {
        // Wait for the cancelled work to end before Dispatchers.Main goes away: an IO step
        // still finishing (the Linux setup) would come back to Main while resetMain() runs.
        kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeoutOrNull(10_000) {
                vms.forEach { vm -> vm.viewModelScope.coroutineContext[kotlinx.coroutines.Job]?.cancelAndJoin() }
            }
        }
        Thread.setDefaultUncaughtExceptionHandler(previousHandler)
        Dispatchers.resetMain()
        CrashGuard.takeRecoveryLevel()
    }

    /**
     * A started environment. The one-time language detection is marked as done, as on every
     * install past its first run: it runs on IO during the constructor and races the
     * init-order bug (RECOVERY-NPE), which would make unrelated tests fail at random.
     */
    private fun env() = Fakes.Env(tmp.newFolder()).markDebianInstalled().also {
        it.prefs("slayer_editor").edit().putBoolean("languagesDetected", true).apply()
    }

    private fun vm(env: Fakes.Env) = EditorViewModel(env.app).also { vms += it }

    /** Waits for [condition]; generous, since IO runs on real threads of a possibly busy build. */
    private fun waitUntil(ms: Long = 10_000, condition: () -> Boolean): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end) {
            if (condition()) return true
            Thread.sleep(20)
        }
        return condition()
    }

    private fun EditorViewModel.activeId() = state.value.activeTabId!!

    // ── Startup ──

    @Test
    fun startsOnAFreshInstall() {
        val vm = vm(env())
        assertTrue(vm.state.value.terminalTabs.isNotEmpty())
        Thread.sleep(300) // let the start-up work on IO run
        assertTrue("crashed while starting: $uncaught", uncaught.isEmpty())
    }

    @Test
    fun startingInRecoveryModeDoesNotCrash() {
        // The Safe start shortcut takes the same path as the start after a crash or freeze.
        CrashGuard.requestSafeStart()
        val vm = try {
            vm(env())
        } catch (e: Throwable) {
            fail("the view model could not be created in recovery mode: $e")
            return
        }
        assertEquals(1, vm.state.value.recoveryLevel)
    }

    // ── Persistence (every saved setting must come back after a restart) ──

    @Test
    fun tabsAndSettingsSurviveARestart() {
        val env = env()
        val vm = vm(env)
        vm.newTab("keep.py")
        val id = vm.activeId()
        vm.onTextChange(id, TextFieldValue("print('kept')\n"))
        vm.setThemePreset(ThemePreset.entries.last())
        vm.toggleTheme()
        vm.setFontSize(20f)
        vm.setDockPosition(DockPosition.LEFT)
        vm.setToolbarOrder(ToolbarItem.DEFAULT.reversed())
        vm.setTabSize(2)
        vm.toggleWordWrap()
        vm.setUiScale(1.25f)
        vm.saveBuildGroup("both", listOf("/root/a.c", "/root/b.c"))
        vm.setTemplate("C", "// mine\n")
        vm.addCustomLanguage("Lua", "lua", "lua", "")
        vm.persistState(sync = true)

        val again = vm(env).state.value
        val tab = again.tabs.single()
        assertEquals("keep.py", tab.fileName)
        assertEquals("print('kept')\n", tab.content)
        assertTrue(tab.isModified)
        assertEquals(ThemePreset.entries.last(), again.themePreset)
        assertEquals(vm.state.value.isDarkTheme, again.isDarkTheme)
        assertEquals(20f, again.fontSize)
        assertEquals(DockPosition.LEFT, again.dockPosition)
        assertEquals(ToolbarItem.DEFAULT.reversed(), again.toolbarOrder)
        assertEquals(2, again.tabSize)
        assertTrue(again.wordWrap)
        assertEquals(1.25f, again.uiScale, 0.001f)
        assertEquals(listOf(BuildGroup("both", listOf("/root/a.c", "/root/b.c"))), again.buildGroups)
        assertEquals("// mine\n", again.languageTemplates["C"])
        assertEquals("Lua", again.customLanguages.single().name)
    }

    @Test
    fun anUnsavedTabSurvivesAFailedSessionWrite() {
        assumeFalse("root ignores file permissions", Shell.isRoot)
        val env = env()
        val vm = vm(env)
        vm.newTab("draft.c")
        vm.onTextChange(vm.activeId(), TextFieldValue("int unsaved_work;\n"))
        val session = File(env.files, "session").apply { mkdirs() }
        session.setWritable(false) // disk full / I/O error while writing the tab's text
        try {
            vm.persistState(sync = true)
        } finally {
            session.setWritable(true)
        }
        val restored = vm(env).state.value.tabs
        assertTrue("the unsaved tab disappeared after the restart", restored.any { it.content == "int unsaved_work;\n" })
    }

    // ── Saving ──

    @Test
    fun aFailedSaveDoesNotCrashTheApp() {
        assumeFalse("root ignores file permissions", Shell.isRoot)
        val vm = vm(env())
        vm.newTab("main.c")
        val project = vm.projectDirectory()
        project.setWritable(false) // read-only folder (or a full disk)
        try {
            vm.save()
            waitUntil { uncaught.isNotEmpty() || vm.state.value.toastMessage != null }
        } finally {
            project.setWritable(true)
        }
        assertTrue("a failed save crashed the app: ${uncaught.firstOrNull()}", uncaught.isEmpty())
        assertTrue("the failed save must be reported to the user", vm.state.value.toastMessage != null)
    }

    @Test
    fun saveWritesTheTabAndClearsTheModifiedMark() {
        val vm = vm(env())
        vm.newTab("hello.c")
        vm.onTextChange(vm.activeId(), TextFieldValue("int main(void) { return 0; }\n"))
        vm.save()
        assertTrue(waitUntil { vm.state.value.saveCount > 0 })
        val tab = vm.state.value.tabs.single()
        assertFalse(tab.isModified)
        assertEquals("/root/SlayerEditor/hello.c", tab.filePath)
        assertEquals("int main(void) { return 0; }\n", File(vm.projectDirectory(), "hello.c").readText())
        assertTrue(uncaught.isEmpty())
    }

    @Test
    fun undoingBackToTheSavedTextIsNotAModification() {
        val vm = vm(env())
        vm.newTab("u.c")
        vm.save()
        assertTrue(waitUntil { vm.state.value.saveCount > 0 })
        val saved = vm.state.value.tabs.single().content
        vm.onTextChange(vm.activeId(), TextFieldValue(saved + "x"))
        assertTrue(vm.state.value.tabs.single().isModified)
        vm.undo()
        assertEquals(saved, vm.state.value.tabs.single().content)
        assertFalse("back at the saved text, the tab still shows unsaved changes", vm.state.value.tabs.single().isModified)
    }

    // ── Paths typed by the user never leave the project / the Debian root ──

    private fun filesNamed(base: File, name: String, outside: File): List<File> =
        base.walkTopDown().filter { it.name == name && !it.canonicalPath.startsWith(outside.canonicalPath + File.separator) }.toList()

    @Test
    fun aNewFileNameCannotLeaveTheProject() {
        val env = env()
        val vm = vm(env)
        vm.newTab("../../../../escaped.c")
        vm.save()
        waitUntil {
            filesNamed(env.base, "escaped.c", env.rootfs).isNotEmpty() ||
                vm.state.value.toastMessage != null || vm.state.value.saveCount > 0
        }
        val outside = filesNamed(env.base, "escaped.c", env.rootfs)
        assertTrue("New File wrote outside Debian: $outside", outside.isEmpty())
        assertTrue("the name must be refused (with a message) or saved inside the project",
            vm.state.value.toastMessage != null || vm.state.value.saveCount > 0)
    }

    @Test
    fun saveAsCannotLeaveTheDebianRoot() {
        val env = env()
        val vm = vm(env)
        vm.newTab("a.c")
        vm.saveAsToPath("/root/../../..", "b.c")
        val decided = waitUntil { vm.state.value.saveCount > 0 || vm.state.value.toastMessage != null }
        val outside = filesNamed(env.base, "b.c", env.rootfs)
        assertTrue("Save As wrote outside Debian: $outside", outside.isEmpty())
        assertTrue("the folder must be refused (with a message) or the file saved inside Debian", decided)
    }

    @Test
    fun theProjectFolderMustBeAPlainFolderInsideDebian() {
        val env = env()
        val vm = vm(env)
        val system = listOf("", "usr", "etc", "bin", "lib", "proc", "sys", "dev", "var").map { File(env.rootfs, it).canonicalPath }
        for (bad in listOf("/", "/usr", "/etc", "/root/../..", "../../..")) {
            vm.setDefaultProjectDir(bad)
            val dir = vm.projectDirectory().canonicalPath
            assertTrue("'$bad' made the project folder $dir", dir.startsWith(env.rootfs.canonicalPath + File.separator) && dir !in system)
        }
    }

    // ── Tabs ──

    @Test
    fun reorderingWithStaleIndicesDoesNotCrash() {
        val vm = vm(env())
        vm.newTab("a.c")
        vm.newTab("b.c")
        try {
            vm.reorderTabs(5, 0)
        } catch (e: IndexOutOfBoundsException) {
            fail("reorderTabs(5, 0) with two tabs crashed: $e")
        }
    }

    @Test
    fun newTabsGetTheirLanguageFromTheExtension() {
        val vm = vm(env())
        vm.newTab("x.py")
        assertEquals(Language.PYTHON, vm.state.value.tabs.last().language)
        vm.newTab("notes.md")
        assertEquals(Language.TEXT, vm.state.value.tabs.last().language)
        vm.newTab("Makefile")
        assertTrue("a Makefile keeps tab indentation", vm.state.value.tabs.last().indentWithTabs)
    }

    // ── Installs in the background ──

    @Test
    fun closingTheScreenKeepsTheInstallServiceUntilTheInstallEnds() {
        // Stopped at once, Android would freeze the install. Never stopped (5.0.0, closed while
        // Debian was being set up), its notification stayed there with nothing running.
        val env = env()
        val vm = vm(env)
        Privates.set(vm, "installPollMs", 20L)
        val install = ProcessBuilder("sleep", "60").start()
        try {
            @Suppress("UNCHECKED_CAST")
            (Privates.get(vm, "lspProcesses") as MutableSet<Process>).add(install)
            InstallService.start(env.app, vm)
            Privates.call(vm, "onCleared")
            Thread.sleep(300)
            Mockito.verify(env.app, Mockito.never()).stopService(any())
            install.destroy()
            assertTrue(waitUntil { runCatching { Mockito.verify(env.app).stopService(any()) }.isSuccess })
        } finally {
            install.destroyForcibly()
        }
    }

    // ── What Android's backup brings into a new install ──

    /** An empty program at [path] in Debian (a command counts as installed when its file has something in it). */
    private fun Fakes.Env.program(path: String) = File(rootfs, path).apply { parentFile!!.mkdirs(); writeText("#!/bin/sh\n") }

    private fun EditorViewModel.offered() = availableLanguages().map { it.label }

    @Test
    fun newFileOffersNoLanguageWhoseToolIsGone() {
        // A phone offered LLVM IR with only C, C++ and Python installed: Android had restored
        // the settings of the previous install, where Clang was there.
        val env = env()
        listOf("usr/bin/gcc", "usr/bin/clang").forEach { env.program(it) }
        var vm = vm(env)
        vm.detectLanguagesNow {}
        assertTrue(waitUntil { vm.offered() == listOf("C", "LLVM IR") })
        File(env.rootfs, "usr/bin/clang").delete() // apt remove, Debian reinstalled, or a new install
        assertEquals(listOf("C"), vm.offered())
        vm = restart(env, vm)
        assertEquals("the language and its settings are kept for when Clang is back", listOf("LLVM IR"), vm.state.value.customLanguages.map { it.name })
        assertEquals(listOf("C"), vm.offered())
        env.program("usr/bin/clang")
        assertEquals(listOf("C", "LLVM IR"), vm.offered())
    }

    @Test
    fun newFileFindsWhatWasInstalledSinceItLastOpened() {
        val env = env()
        env.program("usr/bin/gcc")
        var vm = vm(env)
        fun opened() = kotlinx.coroutines.runBlocking { vm.languagesForNewFile() }.map { it.label }
        assertEquals(listOf("C"), opened())
        listOf("usr/bin/ruby", "usr/bin/perl").forEach { env.program(it) } // apt install, in a terminal
        assertEquals(listOf("C", "Ruby", "Perl"), opened())
        vm.removeCustomLanguage("Perl")
        assertEquals("removed in Settings, still in Debian", listOf("C", "Ruby"), opened())
        vm = restart(env, vm)
        assertEquals(listOf("C", "Ruby"), opened())
        vm.detectLanguagesNow {}
        assertTrue("asked for in Settings", waitUntil { opened() == listOf("C", "Ruby", "Perl") })
    }

    @Test
    fun newFileHidesNoLanguageThatMayBeThere() {
        val env = env()
        val vm = vm(env)
        vm.addCustomLanguage("Zig", "zig run", "zig", "") // not in the catalog
        vm.addCustomLanguage("Go", "tinygo run", "go", "") // the user's own tool
        vm.addCustomLanguage("Rust", "rustc", "rs", "")
        vm.addCustomLanguage("Ruby", "ruby", "rb", "")
        vm.addCustomLanguage("Kotlin", "kotlin", "kt", "")
        assertEquals(listOf("Zig", "Go"), vm.offered())
        // Installed without apt: rustup, rbenv and SDKMAN.
        listOf("root/.cargo/bin/rustc", "root/.rbenv/shims/ruby", "root/.sdkman/candidates/kotlin/current/bin/kotlin").forEach { env.program(it) }
        assertEquals(listOf("Zig", "Go", "Rust", "Ruby", "Kotlin"), vm.offered())
    }

    @Test
    fun theInstallNotificationSaysWhatTheTickerSays() {
        // It used to say the same sentence from the first byte of Debian to the last package.
        val env = env()
        Mockito.doAnswer { "Installing ${it.getArgument<Any>(1)}" }.`when`(env.app)
            .getString(Mockito.eq(R.string.install_status_package), any())
        val vm = vm(env)
        fun ticker(text: String?) {
            @Suppress("UNCHECKED_CAST")
            (Privates.get(vm, "_state") as MutableStateFlow<EditorUiState>).update { it.copy(installStatus = text) }
        }
        fun terminal(text: String) =
            (Privates.get(vm, "terminals") as com.slayereditor.app.engine.TerminalHub).append(vm.state.value.activeTerminalId, text)
        Privates.set(vm, "installNoticeMs", 300L)
        val shown = Collections.synchronizedList(mutableListOf<String?>())
        fun shows(text: String) {
            val last = waitUntil(3_000) { shown.lastOrNull() == text }
            assertTrue("$text is not the last of $shown", last)
        }
        val service = InstallService()
        val post = InstallService.post
        InstallService.post = { _, text -> shown += text }
        try {
            InstallService.start(env.app, vm)
            Privates.set(service, "running", true)
            Privates.set(vm, "installServiceOn", true)
            (1..50).forEach { ticker("Downloading: $it%") }
            shows("Downloading: 50%")
            assertTrue("one text at a time, not one per percent: $shown", shown.size <= 3)
            // An install without the ticker (a language server, apt in a terminal).
            ticker(null)
            terminal("Get:1 http://deb.debian.org/debian trixie/main clangd\r\nUnpacking libclang1:arm64 (19.1.7) ...\r\n")
            shows("Installing libclang1")
            terminal("Processing triggers for man-db (2.13) ...\r\n")
            terminal("Setting up clangd-19 (19.1.7) ...\r\nSetting up clangd (19.0) ...\r\n")
            shows("Installing clangd")
            // Many packages at once: the last one shows next, instead of each waiting its turn
            // (which would end up holding back the terminal itself).
            shown.clear()
            (1..300).forEach { terminal("Unpacking lib$it (1.0) ...\r\n") }
            shows("Installing lib300")
            assertTrue("$shown", shown.size <= 3)
        } finally {
            InstallService.stop(env.app, vm)
            InstallService.post = post
        }
    }

    @Test
    fun theNotificationPermissionIsAskedAgainInANewInstall() {
        // "Already asked" came back with the backup while the permission itself was off
        // again: the new install never asked, and its installs showed no notification.
        val env = env()
        vm(env).notificationPermissionAsked()
        assertTrue(env.prefs("slayer_health").getBoolean("notificationPermissionAsked", false))
        assertFalse("the backup would take it to the next install", env.prefs("slayer_editor").contains("notificationPermissionAsked"))
    }

    @Test
    fun recentFilesAreCappedAndDeduplicated() {
        val env = env()
        val vm = vm(env)
        val project = vm.projectDirectory()
        repeat(20) { i -> File(project, "f$i.txt").writeText("$i") }
        repeat(20) { i -> vm.openFile(File(project, "f$i.txt")) }
        assertTrue(waitUntil { vm.state.value.tabs.size == 20 })
        vm.openFile(File(project, "f3.txt")) // already open: only selected
        val recent = vm.state.value.recentFiles
        assertEquals(15, recent.size)
        assertEquals(recent.distinct(), recent)
        assertNotNull(vm.state.value.tabs.find { it.fileName == "f3.txt" })
    }

    // ── Findings of the third review (open: pending) ──

    /** Ends [old] the way a killed process does (its saved state stays) and starts the app again. */
    @Test
    fun theMenuShowsLspOffWhileItsServerIsNotInstalled() {
        // A phone showed LSP on for Go with no gopls: the switch was saved on, then the
        // install failed or the app was closed before it ended. The menu now shows the
        // server as it is, and turning it on offers the install again.
        val env = env()
        var vm = vm(env)
        vm.newTab("main.go")
        vm.setLspEnabled("GO", true)
        assertEquals(true, vm.state.value.lspConfigs["GO"]?.enabled)
        vm = restart(env, vm) // closed before installing: the switch stays on, saved
        assertEquals(true, vm.state.value.lspConfigs["GO"]?.enabled)
        assertTrue(waitUntil { vm.state.value.lspInstallStates["GO"] == LspInstallState.NOT_INSTALLED })
        assertTrue(waitUntil { vm.state.value.tabs.any { it.id == vm.state.value.activeTabId && it.fileName == "main.go" } })
        assertFalse("no gopls: the menu must show LSP off", vm.isLspEnabledForActiveTab())
        vm.toggleLspForActiveTab()
        assertTrue("turning it on asks to install the server",
            waitUntil { vm.state.value.lspSuggestKey == "GO" || vm.state.value.lspInstallRequest == "GO" })
        assertTrue("crashed: $uncaught", uncaught.isEmpty())
    }

    private fun restart(env: Fakes.Env, old: EditorViewModel): EditorViewModel {
        old.persistState(sync = true)
        old.viewModelScope.cancel() // no late debounced save from the old instance
        return vm(env)
    }

    @Test
    fun aSaveAfterARestartKeepsTheUntouchedLinesOfATabFile() {
        val env = env()
        val vm = vm(env)
        val file = File(vm.projectDirectory(), "mix.c").apply { writeText("\tint a;\n    int b; // spaces\n\tint c;\n") }
        vm.openFile(file)
        assertTrue(waitUntil { vm.state.value.tabs.any { it.fileName == "mix.c" } })
        val again = restart(env, vm)
        val id = again.state.value.tabs.single { it.fileName == "mix.c" }.id
        again.selectTab(id)
        again.onTextChange(id, TextFieldValue(again.state.value.activeTextFieldValue.text.replace("int c;", "int c2;")))
        again.save()
        assertTrue(waitUntil { again.state.value.saveCount > 0 })
        assertEquals("\tint a;\n    int b; // spaces\n\tint c2;\n", file.readText())
    }

    @Test
    fun loadingAProfileOrResettingKeepsItsLanguage() {
        val env = env()
        val vm = vm(env)
        vm.setAppLanguage("de")
        vm.saveProfile("German")
        vm.setAppLanguage("fr")
        vm.loadProfile("German")
        assertEquals("de", vm.state.value.appLanguage)
        val prefs = env.prefs("slayer_editor")
        assertEquals("the language the next start applies", "de", prefs.getString("app_language", null))
        vm.resetDefaults()
        assertEquals("system", prefs.getString("app_language", null))
    }

    /**
     * MainActivity applies the saved "app_language", then the interface applies the view
     * model's. Two different ones made the activity start over and over: a black screen
     * that took no taps.
     */
    @Test
    fun theSavedLanguageAndTheOneShownAreTheSameAfterEveryStart() {
        fun startWith(uiState: String?, saved: String?): Pair<String, String> {
            val env = env()
            env.prefs("slayer_editor").edit().apply {
                if (uiState != null) putString("ui_state", uiState)
                if (saved != null) putString("app_language", saved)
            }.apply()
            val shown = vm(env).state.value.appLanguage
            return shown to (env.prefs("slayer_editor").getString("app_language", "system") ?: "system")
        }
        assertEquals("only in the session", "de" to "de", startWith("""{"appLanguage":"de"}""", null))
        assertEquals("the session cannot be read", "de" to "de", startWith("{broken", "de"))
        assertEquals("no session", "de" to "de", startWith(null, "de"))
        assertEquals("different", "de" to "de", startWith("""{"appLanguage":"fr"}""", "de"))
        assertEquals("never chosen", "system" to "system", startWith(null, null))
    }

    @Test
    fun unsavedTabsSurviveAStartWhileDebianIsMissing() {
        val env = env()
        val vm = vm(env)
        vm.newTab("draft.py")
        vm.onTextChange(vm.activeId(), TextFieldValue("unsaved = 1\n"))
        // A reinstall killed half-way (the old Debian deleted, the new one not unpacked yet).
        File(env.linux, ".debian_installed_v4").delete()
        val during = restart(env, vm)
        env.markDebianInstalled()
        val after = restart(env, during)
        assertTrue("the unsaved tab is gone", after.state.value.tabs.any { it.content == "unsaved = 1\n" })
    }

    @Test
    fun aLinkInsideDebianOpensTheFileItPointsTo() {
        val env = env()
        val vm = vm(env)
        File(env.rootfs, "etc").mkdirs()
        File(env.rootfs, "etc/hostname").writeText("debian-side\n")
        val link = File(vm.projectDirectory(), "host.txt")
        java.nio.file.Files.createSymbolicLink(link.toPath(), java.nio.file.Paths.get("/etc/hostname"))
        vm.openFile(link)
        waitUntil { vm.state.value.tabs.isNotEmpty() || vm.state.value.toastMessage != null }
        assertTrue("the tab must show Debian's /etc/hostname", vm.state.value.tabs.singleOrNull()?.content == "debian-side\n")
    }

    @Test
    fun aMoveDoesNotReplaceALinkOfTheSameName() {
        val vm = vm(env())
        val project = vm.projectDirectory()
        val src = File(project, "a.c").apply { writeText("int a;\n") }
        val link = File(File(project, "dest").apply { mkdirs() }, "a.c")
        java.nio.file.Files.createSymbolicLink(link.toPath(), java.nio.file.Paths.get("/nonexistent-target"))
        val moved = vm.moveFile(src, "/root/SlayerEditor/dest")
        assertFalse("the name is taken: the move must be refused", moved)
        assertTrue(java.nio.file.Files.isSymbolicLink(link.toPath()))
    }

    @Test
    fun aRecoveredCopyKeepsTheFilesTabs() {
        val env = env()
        val vm = vm(env)
        val file = File(vm.projectDirectory(), "Makefile").apply { writeText("all:\n\techo hi\n") }
        vm.openFile(file)
        assertTrue(waitUntil { vm.state.value.tabs.isNotEmpty() })
        vm.onTextChange(vm.activeId(), TextFieldValue(vm.state.value.activeTextFieldValue.text + "# edited\n"))
        vm.persistState(sync = true)
        vm.viewModelScope.cancel()
        CrashGuard.requestSafeStart() // the start after a crash takes the same path
        val again = vm(env)
        val dir = again.state.value.recoveredDir
        assertNotNull("the unsaved tab was not written to a recovery folder", dir)
        val recovered = File(env.rootfs, dir!!.removePrefix("/") + "/Makefile")
        assertTrue(recovered.readText().contains("\techo hi"))
    }

    // ── Files changed outside the editor (sed, git pull, vim in the terminal) ──

    /** [text] in a file of the project, open in the active tab. */
    private fun EditorViewModel.opened(name: String, text: String): File {
        val file = File(projectDirectory(), name).apply { writeText(text) }
        openFile(file)
        assertTrue(waitUntil { state.value.tabs.any { it.fileName == name } })
        return file
    }

    @Test
    fun savingATabWithoutEditsNeverUndoesAnOutsideChange() {
        val vm = vm(env())
        val file = vm.opened("a.c", "int old;\n")
        file.writeText("int fromGitPull;\n")
        vm.save()
        assertTrue("the tab must show the file", waitUntil { vm.state.value.activeTextFieldValue.text == "int fromGitPull;\n" })
        Thread.sleep(200)
        assertEquals("int fromGitPull;\n", file.readText())
        assertFalse(vm.state.value.tabs.single().isModified)
    }

    @Test
    fun runningATabWithoutEditsNeverUndoesAnOutsideChange() {
        val vm = vm(env())
        val file = vm.opened("a.c", "int old;\n")
        file.writeText("int fromSed;\n")
        vm.run()
        assertTrue("the tab must show the file", waitUntil { vm.state.value.activeTextFieldValue.text == "int fromSed;\n" })
        Thread.sleep(200)
        assertEquals("int fromSed;\n", file.readText())
    }

    @Test
    fun aChangeMadeWhileTheAppWasClosedIsKept() {
        val env = env()
        val vm = vm(env)
        val file = vm.opened("a.c", "int old;\n")
        vm.persistState(sync = true)
        vm.viewModelScope.cancel()
        file.writeText("int whileClosed;\n")
        val again = vm(env)
        again.save()
        assertTrue("the tab must show the file", waitUntil { again.state.value.activeTextFieldValue.text == "int whileClosed;\n" })
        Thread.sleep(200)
        assertEquals("int whileClosed;\n", file.readText())
    }

    private fun EditorViewModel.type(text: String) = onTextChange(activeId(), TextFieldValue(text))

    /** A tab with edits whose file changed outside, after Save asked which text stays. */
    private fun conflict(vm: EditorViewModel): File {
        val file = vm.opened("a.c", "int old;\n")
        vm.type("int mine;\n")
        file.writeText("int theirs;\n")
        vm.save()
        assertTrue("the user must be asked", waitUntil { vm.state.value.diskConflict != null })
        assertEquals("nothing is written before the answer", "int theirs;\n", file.readText())
        assertEquals("int mine;\n", vm.state.value.activeTextFieldValue.text)
        return file
    }

    @Test
    fun anEditedTabAsksBeforeReplacingAnOutsideChange() {
        val vm = vm(env())
        val file = conflict(vm)
        vm.dismissDiskConflict()
        Thread.sleep(200)
        assertEquals("cancel leaves the file", "int theirs;\n", file.readText())
        assertTrue("cancel leaves the edits", vm.state.value.tabs.single().isModified)
        vm.save()
        assertTrue("and the next save asks again", waitUntil { vm.state.value.diskConflict != null })
        vm.keepTabText()
        assertTrue(waitUntil { file.readText() == "int mine;\n" })
        assertTrue(waitUntil { !vm.state.value.tabs.single().isModified })
        assertEquals(null, vm.state.value.diskConflict)
    }

    @Test
    fun loadingTheFileKeepsTheEditsInUndo() {
        val vm = vm(env())
        val file = conflict(vm)
        vm.loadFileText()
        assertTrue(waitUntil { vm.state.value.activeTextFieldValue.text == "int theirs;\n" })
        assertFalse(vm.state.value.tabs.single().isModified)
        assertTrue(vm.state.value.canUndo)
        vm.undo()
        assertEquals("int mine;\n", vm.state.value.activeTextFieldValue.text)
        assertTrue(vm.state.value.tabs.single().isModified)
        vm.save() // the user has seen the file: no second question
        assertTrue(waitUntil { file.readText() == "int mine;\n" })
    }

    @Test
    fun aChangeAfterTheQuestionIsAskedAboutToo() {
        val vm = vm(env())
        val file = conflict(vm)
        file.writeText("int theirsAgain;\n")
        vm.keepTabText()
        assertTrue(waitUntil { vm.state.value.diskConflict != null })
        assertEquals("int theirsAgain;\n", file.readText())
    }

    @Test
    fun closingWithSaveWaitsForTheAnswer() {
        val vm = vm(env())
        val file = vm.opened("a.c", "int old;\n")
        vm.type("int mine;\n")
        file.writeText("int theirs;\n")
        vm.saveTabAndClose(vm.activeId())
        assertTrue(waitUntil { vm.state.value.diskConflict != null })
        assertEquals("the tab stays open with the edits", "int mine;\n", vm.state.value.tabs.single().content)
        vm.keepTabText()
        assertTrue(waitUntil { vm.state.value.tabs.isEmpty() })
        assertEquals("int mine;\n", file.readText())
    }

    @Test
    fun openTabsFollowTheirFiles() {
        val vm = vm(env())
        val a = vm.opened("a.c", "int a;\n")
        val b = vm.opened("b.c", "int b;\n")
        vm.type("int bEdited;\n")
        vm.setAppVisible(false)
        a.writeText("int a2;\n")
        b.writeText("int b2;\n")
        vm.setAppVisible(true)
        assertTrue("back in the app, the tab without edits shows its file",
            waitUntil { vm.state.value.tabs.first { it.fileName == "a.c" }.content == "int a2;\n" })
        assertEquals("the edits stay", "int bEdited;\n", vm.state.value.activeTextFieldValue.text)
        assertEquals("no question while the user is not saving", null, vm.state.value.diskConflict)
        a.writeText("int a3;\n")
        vm.selectTab(vm.state.value.tabs.first { it.fileName == "a.c" }.id)
        assertTrue("shown again, it is compared again", waitUntil { vm.state.value.activeTextFieldValue.text == "int a3;\n" })
        assertTrue("crashed: $uncaught", uncaught.isEmpty())
    }

    /** Edits and saves the active tab twice, which only its own saves changed: no question, nothing dropped. */
    private fun savesWithoutAsking(vm: EditorViewModel, file: File, what: String) {
        for (i in 1..2) {
            vm.type(vm.state.value.activeTextFieldValue.text + "x$i\n")
            vm.save()
            assertTrue("$what, save $i: ${vm.state.value.diskConflict}", waitUntil { !vm.state.value.tabs.first { it.id == vm.activeId() }.isModified })
            assertEquals(what, null, vm.state.value.diskConflict)
            assertTrue("$what: the edit was dropped", file.readText().contains("x$i\n"))
        }
    }

    @Test
    fun theEditorsOwnWritesAreNotOutsideChanges() {
        val env = env()
        var vm = vm(env)
        val tabs = vm.opened("Makefile", "all:\n\techo hi\n")
        savesWithoutAsking(vm, tabs, "tab-indented file")
        assertTrue(tabs.readText().contains("\n\techo hi\n"))
        vm = restart(env, vm)
        savesWithoutAsking(vm, tabs, "after a restart")
        val latin = File(vm.projectDirectory(), "l.txt").apply { writeBytes("caf\u00e9\n".toByteArray(Charsets.ISO_8859_1)) }
        vm.openFile(latin)
        assertTrue(waitUntil { vm.state.value.tabs.any { it.fileName == "l.txt" } })
        savesWithoutAsking(vm, latin, "Latin-1 file")
        vm.renameFile(latin, "m.txt")
        val renamed = File(vm.projectDirectory(), "m.txt")
        savesWithoutAsking(vm, renamed, "renamed file")
        val other = File(vm.projectDirectory(), "other.txt").apply { writeText("someone else\n") }
        vm.saveAsToPath("/root/SlayerEditor", "other.txt") // replacing it was confirmed in the dialog
        assertTrue(waitUntil { other.readText().contains("x2") })
        savesWithoutAsking(vm, other, "Save As")
        val touched = other.readText()
        other.setLastModified(1_000_000_000_000)
        savesWithoutAsking(vm, other, "touched, same content")
        assertTrue(other.readText().startsWith(touched))
    }

    @Test
    fun aSaveKeepsIndentationChangedOutside() {
        val vm = vm(env())
        val file = vm.opened("a.go", "func a() {\n    b()\n}\n")
        file.writeText("func a() {\n\tb()\n}\n") // gofmt -w in the terminal: the editor shows the same text
        vm.save()
        Thread.sleep(300)
        vm.type(vm.state.value.activeTextFieldValue.text + "// end\n")
        vm.save()
        assertTrue(waitUntil { file.readText().endsWith("// end\n") })
        assertEquals("func a() {\n\tb()\n}\n// end\n", file.readText())
    }

    @Test
    fun savingBringsBackADeletedFile() {
        val vm = vm(env())
        val file = vm.opened("a.c", "int a;\n")
        file.delete()
        vm.save()
        assertTrue(waitUntil { file.isFile })
        assertEquals("int a;\n", file.readText())
    }

    @Test
    fun aSessionFromAnOlderVersionStillSaves() {
        val env = env()
        val vm = vm(env)
        val a = vm.opened("a.c", "int a;\n")
        val b = vm.opened("b.c", "int b;\n")
        vm.type("int bEdited;\n")
        vm.persistState(sync = true)
        vm.viewModelScope.cancel()
        val prefs = env.prefs("slayer_editor")
        val saved = prefs.getString("ui_state", null)!!
        prefs.edit().putString("ui_state", saved.replace("diskVersion", "unknown")).apply()
        a.writeText("int a2;\n")
        val again = vm(env)
        again.save() // b.c, edited: who changed the file cannot be known, so the edits win
        assertTrue(waitUntil { b.readText() == "int bEdited;\n" })
        assertEquals(null, again.state.value.diskConflict)
        again.selectTab(again.state.value.tabs.first { it.fileName == "a.c" }.id)
        again.save()
        assertTrue(waitUntil { again.state.value.activeTextFieldValue.text == "int a2;\n" })
        assertEquals("int a2;\n", a.readText())
    }

    @Test
    fun aFileThatBecameABinaryIsNotReplacedWithoutAsking() {
        val vm = vm(env())
        val file = vm.opened("a.c", "int a;\n")
        val binary = byteArrayOf(0x7f, 0x45, 0x4c, 0x46, 0, 0, 0, 1)
        file.writeBytes(binary)
        vm.save()
        assertTrue(waitUntil { vm.state.value.diskConflict != null })
        assertTrue(file.readBytes().contentEquals(binary))
        vm.loadFileText()
        assertTrue("says why it cannot be shown", waitUntil { vm.state.value.toastMessage != null })
        assertEquals("int a;\n", vm.state.value.activeTextFieldValue.text)
        assertTrue(file.readBytes().contentEquals(binary))
    }

    @Test
    fun aSaveWritesTheTabAsItIsWhenItsTurnComes() {
        // Save and Run wait while the open files are compared with the disk: the tab may be
        // reloaded in between, and the text it had when the button was tapped is out of date.
        val vm = vm(env())
        val file = vm.opened("a.c", "int old;\n")
        val turn = Privates.get(vm, "diskMutex") as kotlinx.coroutines.sync.Mutex
        assertTrue(waitUntil { turn.tryLock() })
        vm.save()
        vm.run()
        Thread.sleep(200)
        vm.type("int newer;\n")
        turn.unlock()
        assertTrue(waitUntil { file.readText() == "int newer;\n" })
        Thread.sleep(300)
        assertEquals("the text of the tap was written", "int newer;\n", file.readText())
        assertFalse(vm.state.value.tabs.single().isModified)
    }
}
