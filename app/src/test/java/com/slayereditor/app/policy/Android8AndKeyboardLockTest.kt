package com.slayereditor.app.policy

import android.content.Context
import android.view.inputmethod.EditorInfo
import com.slayereditor.app.testing.Shell
import com.slayereditor.app.testing.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import org.mockito.Mockito
import java.io.File
import java.security.MessageDigest

/**
 * Two promises of the app, checked on every build:
 *
 * - It keeps working on Android 8 (API 26): the minimum SDK, a release build that fails on
 *   any API newer than that, the native programs tested there, and a terminal page an
 *   Android 8 WebView can run.
 * - With the screen keyboard locked from the toolbar, the keyboard never opens: not in the
 *   terminal, not in the editor, not in the fields of Settings and the dialogs.
 */
class Android8AndKeyboardLockTest {
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    @get:Rule val tmp = TemporaryFolder()

    private fun kt(path: String) = Sources.stripComments(Sources.kt(path))

    // ── Android 8 ──

    @Test
    fun theAppStillInstallsOnAndroid8() {
        val gradle = Sources.text("build.gradle")
        assertEquals("minSdk", "26", Regex("""minSdk\s*=\s*(\d+)""").find(gradle)?.groupValues?.get(1))
    }

    @Test
    fun aReleaseBuildFailsOnAnApiNewerThanAndroid8() {
        // bundleRelease runs lintVitalRelease, which stops the build only on fatal issues:
        // NewApi (a call that does not exist on API 26) is made fatal so it is one of them.
        val lint = Sources.text("lint.xml")
        assertTrue("lint.xml must keep NewApi fatal", Regex("""<issue\s+id="NewApi"\s+severity="fatal"\s*/>""").containsMatchIn(lint))
        val gradle = Sources.text("build.gradle")
        for (off in listOf("checkReleaseBuilds\\s*=?\\s*false", "abortOnError\\s*=?\\s*false", "disable\\s*\\+?=?.*NewApi")) {
            assertFalse("build.gradle turns the release lint off ($off)", Regex(off).containsMatchIn(gradle))
        }
    }

    private fun sha256(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    @Test
    fun everyBundledNativeProgramIsTheOneTestedOnAndroid8() {
        // proot is tied to the kernel and the system's seccomp policy: Termux's v5.1.107.94 to
        // .105 abort on Android 8's kernel 3.18 when a program forks (fixed in .106, tested
        // there), and the stock x86_64 one cannot run apt there. A changed binary must be tested on Android 8 (arm64 and x86_64), then its
        // sum updated in tools/native-libs.sha256.
        assumeTrue("no tools/ here (it is not in git)", Sources.tools.isDirectory)
        val listed = File(Sources.tools, "native-libs.sha256").readLines()
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .associate { it.substringAfter("  ") to it.substringBefore("  ") }
        val jni = File(Sources.main, "jniLibs")
        val actual = jni.walkTopDown().filter { it.isFile && it.extension == "so" }
            .associate { it.relativeTo(jni).path to sha256(it) }
        assertEquals("tools/native-libs.sha256 must list exactly the bundled libraries", listed.keys, actual.keys)
        for ((path, sum) in actual) assertEquals("$path changed: test it on Android 8, then update its sum", listed[path], sum)
    }

    private val inlineScripts: List<String> by lazy {
        Regex("""<script>([\s\S]*?)</script>""").findAll(File(Sources.assets, "terminal.html").readText()).map { it.groupValues[1] }.toList()
    }

    @Test
    fun theTerminalPageUsesNothingNewerThanItsLegacyTarget() {
        // The *.legacy.min.js copies are built for Chrome 69 (tools/build-legacy-xterm.sh);
        // the page's own code must not need more than that either.
        if (Sources.tools.isDirectory) { // not in git
            val target = Regex("""TARGET=chrome(\d+)""").find(File(Sources.tools, "build-legacy-xterm.sh").readText())
                ?.groupValues?.get(1)?.toInt()
            assertTrue("legacy target $target", target != null && target <= 69)
        }
        val newer = mapOf(
            "replaceAll(" to "String.replaceAll (Chrome 85)",
            "matchAll(" to "String.matchAll (Chrome 73)",
            "fromEntries(" to "Object.fromEntries (Chrome 73)",
            "allSettled(" to "Promise.allSettled (Chrome 76)",
            "??=" to "logical assignment (Chrome 85)",
            "||=" to "logical assignment (Chrome 85)",
            "&&=" to "logical assignment (Chrome 85)",
            ".at(" to "Array/String.at (Chrome 92)",
            "structuredClone(" to "structuredClone (Chrome 98)",
        )
        inlineScripts.forEachIndexed { i, js ->
            for ((token, what) in newer) assertTrue("script #$i uses $what", token !in js)
            assertTrue("script #$i uses numeric separators (Chrome 75)", !Regex("""\b\d+_\d""").containsMatchIn(js))
        }
        // The polyfills the legacy copies rely on stay in the page.
        val loader = inlineScripts.first()
        for (polyfill in listOf("globalThis", "replaceChildren", "queueMicrotask")) assertTrue("polyfill $polyfill", polyfill in loader)
    }

    // ── Screen keyboard lock ──

    @Test
    fun aLockedTerminalOffersTheKeyboardNothingToTypeInto() {
        // The real view class: no text editor and no input connection while locked, so the
        // system has nothing to show a keyboard for.
        val cls = Class.forName("com.slayereditor.app.ui.terminal.TerminalWebView")
        val ctor = cls.declaredConstructors.single { it.parameterCount == 4 }.apply { isAccessible = true }
        val context = Mockito.mock(Context::class.java)
        val onKey: (String) -> Unit = {}
        val locked = ctor.newInstance(context, onKey, true, true) as android.webkit.WebView
        assertFalse("a locked terminal must not be a text editor", locked.onCheckIsTextEditor())
        assertNull("a locked terminal must not give the keyboard an input connection", locked.onCreateInputConnection(EditorInfo()))
        val unlocked = ctor.newInstance(context, onKey, true, false) as android.webkit.WebView
        assertTrue(unlocked.onCheckIsTextEditor())
        assertNotNull(unlocked.onCreateInputConnection(EditorInfo()))
    }

    /** The body of top-level JS function [name] in terminal.html. */
    private fun jsFunction(name: String): String {
        val page = File(Sources.assets, "terminal.html").readText()
        val start = page.indexOf("function $name(")
        require(start >= 0) { "terminal.html has no $name()" }
        return page.substring(start, page.indexOf("\n}\n", start) + 2)
    }

    @Test
    fun theTerminalPageLocksItsInputs() {
        val node = Shell.which("node")
        assumeTrue("needs node", node != null)
        // The page's own lock functions, run against stand-ins for the DOM and xterm.
        val script = """
            var inputLocked = false, calls = [], blurred = false;
            function field() { return { readOnly: false, attrs: {}, setAttribute: function (k, v) { this.attrs[k] = v; }, focus: function () { calls.push('field'); } }; }
            var mobileInput = field();
            var ta = field();
            var terms = { 1: { term: { textarea: ta, focus: function () { calls.push('term'); } } } };
            var activeId = 1;
            function active() { return terms[activeId]; }
            var document = { activeElement: { blur: function () { blurred = true; } } };
            ${jsFunction("applyInputLock")}
            ${jsFunction("setInputLocked")}
            ${jsFunction("focusTerminal")}
            setInputLocked(true);
            focusTerminal();
            var locked = ta.readOnly && ta.attrs.inputmode === 'none' && mobileInput.readOnly &&
                mobileInput.attrs.inputmode === 'none' && blurred && calls.length === 0;
            setInputLocked(false);
            focusTerminal();
            var unlocked = !ta.readOnly && ta.attrs.inputmode === 'text' && mobileInput.attrs.inputmode === 'text' &&
                calls.indexOf('field') >= 0;
            console.log(JSON.stringify({ locked: locked, unlocked: unlocked }));
        """.trimIndent()
        val f = tmp.newFile("lock.js").apply { writeText(script) }
        val r = Shell.run(listOf(node!!, f.path))
        assertEquals(r.out, 0, r.exit)
        assertEquals("""{"locked":true,"unlocked":true}""", r.out.trim().lines().last())
        // New tabs get the lock too, and showing a tab only focuses it when unlocked.
        assertTrue("applyInputLock(terms[id])" in jsFunction("makeTerm"))
        assertTrue("if (!inputLocked) t.term.focus();" in jsFunction("showTerm"))
    }

    @Test
    fun theEditorOpensTheKeyboardOnlyWhenUnlocked() {
        val editor = kt("ui/editor/CodeEditor.kt")
        assertTrue("the editor field must be read-only while locked", Regex("""readOnly\s*=\s*!isKeyboardEnabled""").containsMatchIn(editor))
        var at = editor.indexOf("keyboardController?.show()")
        assertTrue(at >= 0)
        while (at >= 0) {
            // One of the blocks around each show() runs only when the lock is off.
            val headers = enclosingBlocks(editor, at)
            assertTrue(
                "a keyboard show() not inside an `if (... isKeyboardEnabled ...)`:\n${headers.joinToString("\n")}",
                headers.any { it.startsWith("if (") && "isKeyboardEnabled" in it && "!isKeyboardEnabled" !in it },
            )
            at = editor.indexOf("keyboardController?.show()", at + 1)
        }
    }

    /** The headers ("if (x) ", "LaunchedEffect(y) "...) of the blocks enclosing [at], innermost first. */
    private fun enclosingBlocks(code: String, at: Int): List<String> {
        val headers = mutableListOf<String>()
        var depth = 0
        var i = at - 1
        while (i >= 0 && headers.size < 8) {
            when (code[i]) {
                '}' -> depth++
                '{' -> if (depth == 0) headers += code.substring(code.lastIndexOf('\n', i - 1) + 1, i).trim() else depth--
            }
            i--
        }
        return headers
    }

    @Test
    fun lockedFieldsAreReadOnlyEverywhere() {
        // Settings and every dialog use these two fields (see CodePolicyTest): locked, they
        // are read-only, so no input session (and no keyboard) ever starts.
        val lockable = kt("ui/editor/LockableTextField.kt")
        assertEquals("the plain fields only when unlocked", 2, Regex("""if \(!LocalScreenKeyboardLocked\.current\)""").findAll(lockable).count())
        assertEquals("both locked fields read-only", 2, Regex("""readOnly = true""").findAll(lockable).count())
        for (screen in listOf("ui/settings/SettingsSheet.kt", "ui/settings/LspSettings.kt")) {
            val code = kt(screen)
            assertTrue("$screen has no lockable field", "LockableOutlinedTextField(" in code)
            assertTrue("$screen has a raw text field", !Regex("""(?<![\w.])(BasicTextField|OutlinedTextField|TextField)\(""").containsMatchIn(code))
        }
    }

    @Test
    fun theLockReachesEveryScreen() {
        val app = kt("ui/SlayerEditorApp.kt")
        assertTrue("val effectiveKeyboardEnabled = !state.isScreenKeyboardLocked" in app)
        val provider = app.indexOf("KeyboardSuppressionProvider(")
        assertTrue(Regex("""KeyboardSuppressionProvider\(\s*hideKeyboard = !effectiveKeyboardEnabled""").containsMatchIn(app))
        // Everything is composed inside it: the editor, the terminal, Settings and the dialogs.
        for (screen in listOf("CodeEditor(", "TerminalPanel(", "SettingsSheet(", "NewFileDialog(", "SaveAsDialog(", "HelpSheet(")) {
            assertTrue("$screen is outside KeyboardSuppressionProvider", app.indexOf(screen) > provider)
        }
        assertTrue("the terminal must get the lock", "isScreenKeyboardLocked = state.isScreenKeyboardLocked" in app)
        assertTrue("LocalScreenKeyboardLocked provides hideKeyboard" in kt("ui/editor/ToolbarUtils.kt"))
        // The window starts with the keyboard hidden, before any field exists.
        assertTrue("SOFT_INPUT_STATE_ALWAYS_HIDDEN" in kt("MainActivity.kt"))
    }
}
