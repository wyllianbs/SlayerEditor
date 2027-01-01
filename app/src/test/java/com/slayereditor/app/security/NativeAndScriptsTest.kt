package com.slayereditor.app.security

import com.slayereditor.app.testing.Shell
import com.slayereditor.app.testing.Sources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.RandomAccessFile
import java.util.Properties

/**
 * The native PTY bridge, the bundled native programs, the shell scripts and the terminal
 * page: compiled, analyzed and parsed by the tools of the build machine (each check is
 * skipped when its tool is missing).
 */
class NativeAndScriptsTest {
    // A hung tool or pipe fails the test instead of blocking the build.
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    @get:Rule val tmp = TemporaryFolder()

    private val bridge = File(Sources.main, "cpp/slayer_terminal_bridge.c")

    /** The NDK's clang (from local.properties sdk.dir or ANDROID_HOME), or null. */
    private val ndkClang: File? by lazy {
        val props = File(Sources.project, "local.properties").takeIf { it.isFile }
            ?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }
        val sdk = props?.getProperty("sdk.dir") ?: System.getenv("ANDROID_HOME") ?: System.getenv("ANDROID_SDK_ROOT")
        val ndks = sdk?.let { File(it, "ndk").listFiles()?.sortedByDescending { d -> d.name } }.orEmpty()
        ndks.asSequence()
            .flatMap { ndk -> listOf("linux-x86_64", "darwin-x86_64").asSequence().map { File(ndk, "toolchains/llvm/prebuilt/$it/bin/clang") } }
            .firstOrNull { it.canExecute() }
    }

    @Test
    fun theBridgeCompilesWithoutWarningsForBothAbis() {
        val clang = ndkClang
        assumeTrue("needs the Android NDK", clang != null)
        for (target in listOf("aarch64-linux-android26", "x86_64-linux-android26")) {
            val r = Shell.run(
                listOf(
                    clang!!.path, "--target=$target", "-fsyntax-only", "-Werror",
                    "-Wall", "-Wextra", "-Wshadow", "-Wconversion", "-Wsign-conversion", "-Wformat=2", bridge.path,
                ),
            )
            assertEquals("$target:\n${r.out}", 0, r.exit)
        }
    }

    @Test
    fun theStaticAnalyzerFindsNothingInTheBridge() {
        val clang = ndkClang
        assumeTrue("needs the Android NDK", clang != null)
        val r = Shell.run(
            listOf(
                clang!!.path, "--target=aarch64-linux-android26", "--analyze", "-o", "/dev/null",
                "-Xanalyzer", "-analyzer-checker=core,unix,deadcode,nullability",
                bridge.path,
            ),
        )
        assertEquals(r.out, 0, r.exit)
        assertTrue(r.out, !r.out.contains("warning:"))
    }

    /** C source without comments. */
    private fun cCode(c: String) = c.replace(Regex("""/\*[\s\S]*?\*/"""), "").replace(Regex("""//[^\n]*"""), "")

    @Test
    fun theForkedChildOnlyMakesAsyncSignalSafeCalls() {
        val c = cCode(bridge.readText())
        val child = c.substringAfter("if (pid == 0) {").substringBefore("_exit(127);")
        for (unsafe in listOf("malloc", "calloc", "strdup", "free(", "printf", "(*env)", "__android_log", "close_range")) {
            assertTrue("the child calls $unsafe after fork()", unsafe !in child)
        }
        assertTrue("no close_range anywhere: older Androids' seccomp kills the app for it", "close_range" !in c)
        assertTrue("the PTY master is close-on-exec", Regex("""open\("/dev/ptmx",[^)]*O_CLOEXEC""").containsMatchIn(c))
    }

    @Test
    fun theForkedChildStaysOutOfArtsSignalChain() {
        // sigaction() in the app goes through ART's libsigchain, which logs a backtrace when a
        // signal ART handles (SIGSEGV...) is reset: logcat shows it on every shell start
        // (Android 8 and 17). Logging in the child of a multi-threaded process can deadlock
        // it before exec. The child uses the raw system calls instead.
        val child = cCode(bridge.readText()).substringAfter("if (pid == 0) {").substringBefore("_exit(127);")
        for (wrapped in listOf("sigaction", "sigprocmask", "signal", "sigemptyset", "sigfillset")) {
            assertTrue("the child calls $wrapped() (through libsigchain)", !Regex("""(?<![\w_])$wrapped\(""").containsMatchIn(child))
        }
        assertTrue("signals back to SIG_DFL with rt_sigaction", "SYS_rt_sigaction" in child)
        assertTrue("an empty signal mask with rt_sigprocmask", "SYS_rt_sigprocmask" in child)
    }

    /** Smallest p_align of the PT_LOAD segments of an ELF64 little-endian file. */
    private fun minLoadAlignment(f: File): Long = RandomAccessFile(f, "r").use { raf ->
        fun u16(off: Long): Int { raf.seek(off); return raf.read() or (raf.read() shl 8) }
        fun u32(off: Long): Long { raf.seek(off); var v = 0L; for (i in 0 until 4) v = v or (raf.read().toLong() shl (8 * i)); return v }
        fun u64(off: Long): Long { raf.seek(off); var v = 0L; for (i in 0 until 8) v = v or (raf.read().toLong() shl (8 * i)); return v }
        raf.seek(0)
        val magic = ByteArray(6).also { raf.readFully(it) }
        require(magic[0] == 0x7F.toByte() && magic[1] == 'E'.code.toByte() && magic[4] == 2.toByte() && magic[5] == 1.toByte()) { "$f is not ELF64 LE" }
        val phoff = u64(0x20)
        val phentsize = u16(0x36)
        val phnum = u16(0x38)
        (0 until phnum).map { i -> phoff + i.toLong() * phentsize }
            .filter { u32(it) == 1L } // PT_LOAD
            .minOf { u64(it + 0x30) }
    }

    @Test
    fun everyBundledNativeLibrarySupports16KbPages() {
        val libs = File(Sources.main, "jniLibs").walkTopDown().filter { it.isFile && it.extension == "so" }.toList()
        assertTrue(libs.size >= 8)
        val small = libs.filter { minLoadAlignment(it) < 16384 }.map { it.relativeTo(Sources.module).path }
        assertEquals("Google Play requires 16 KB page support", emptyList<String>(), small)
        assertTrue(File(Sources.main, "cpp/CMakeLists.txt").readText().contains("max-page-size=16384"))
    }

    @Test
    fun ideBuildsShipTheTerminalLibraryForEveryAbi() {
        // Android Studio's Run built libslayer_native only for the ABI it chose (arm64 on an
        // x86_64 tablet emulator), next to prebuilt jniLibs for every ABI: Android picked
        // x86_64 and the terminal had no native library.
        val props = File(Sources.project, "gradle.properties").readLines().map { it.trim() }
        assertTrue("gradle.properties must keep android.buildOnlyTargetAbi=false", "android.buildOnlyTargetAbi=false" in props)
        val abis = File(Sources.main, "jniLibs").listFiles()!!.filter { it.isDirectory }.map { it.name }.toSet()
        val filters = Regex("""abiFilters\s+([^\n]+)""").find(File(Sources.module, "build.gradle").readText())!!.groupValues[1]
        assertEquals("every ABI with prebuilt libraries must also build libslayer_native", abis, Regex("\"([^\"]+)\"").findAll(filters).map { it.groupValues[1] }.toSet())
    }

    @Test
    fun theProotIsThePatchedBuild() {
        // Android 8.0 x86_64 blocks legacy syscalls glibc uses (readlink...): apt failed with
        // "realpath (38: Function not implemented)". tools/proot rebuilds proot with the fix;
        // a binary replaced by a stock one would bring the failure back.
        assumeTrue("no tools/ here (it is not in git)", Sources.tools.isDirectory)
        val patch = File(Sources.tools, "proot/slayer-android8-x86_64.patch").readText()
        for (call in listOf("PR_readlink", "PR_alarm", "PR_epoll_create", "PR_inotify_init", "PR_creat", "PR_mknod", "PR_eventfd", "PR_signalfd", "PR_futimesat")) {
            assertTrue("the patch lost $call", "case $call:" in patch)
        }
        // alarm() keeps its result (the seconds left), set at the exit stage.
        assertTrue("alarm's exit-stage result", "alarm_old_value" in patch && "src/syscall/exit.c" in patch)
        // Reproducible and hardened: a fixed commit, not a movable tag; FORTIFY, canaries and
        // full RELRO for proot, none of it for the freestanding loader.
        val build = File(Sources.tools, "proot/build.sh").readText()
        assertTrue("pin proot by commit", Regex("""PROOT_COMMIT=[0-9a-f]{40}""").containsMatchIn(build) && "checkout -q \"\$PROOT_COMMIT\"" in build)
        for (flag in listOf("-D_FORTIFY_SOURCE=2", "-fstack-protector-strong", "-Wl,-z,relro", "-Wl,-z,now", "LOADER_CFLAGS=\"-fno-stack-protector -U_FORTIFY_SOURCE\"")) {
            assertTrue("build.sh lost $flag", flag in build)
        }
        // Outside the device's main user the app's ID is above 65535: with 16-bit answers from
        // getresuid, apt failed with "Could not switch saved set-user-ID" on both ABIs. Termux
        // fixed it in c1cd48d: the build stops if the pinned commit does not contain it, and the
        // pin only changes together with this line.
        assertTrue("32-bit IDs", "PROOT_COMMIT=38186ea7fbdd3b2dafdac8c60d441b4933694109" in build && "UID32_COMMIT=c1cd48d5b93166ce79098bd38256dda994653b6c" in build)
        assertTrue("32-bit IDs are checked", "merge-base --is-ancestor \"\$UID32_COMMIT\" HEAD || {" in build)
        for (step in listOf("[ \"\$abi\" != x86_64 ] || git -C \"\$src\" apply \"\$HERE/slayer-android8-x86_64.patch\"", "TALLOC_SHA256=", "build x86_64 ", "build arm64-v8a ")) {
            assertTrue("build.sh lost $step", step in build)
        }
        val sums = File(Sources.tools, "proot/SHA256SUMS").readLines().filter { it.isNotBlank() }
            .associate { it.substringAfter("  ") to it.substringBefore("  ") }
        val digest = { f: File -> java.security.MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) } }
        for (name in listOf("arm64-v8a", "x86_64").flatMap { listOf("$it/libproot.so", "$it/libproot_loader.so") }) {
            assertEquals("jniLibs/$name is not the build of tools/proot", sums[name], digest(File(Sources.main, "jniLibs/$name")))
        }
    }

    @Test
    fun theShellScriptsAreValidBash() {
        assumeTrue("needs bash", Shell.bash != null)
        val shipped = listOf("install_compilers.sh", "slayer_guard.sh").map { File(Sources.assets, it) }
        val ours = listOf("build-legacy-xterm.sh", "proot/build.sh", "smoke/run-matrix.sh", "smoke/probe.sh").map { File(Sources.tools, it) }
        for (script in if (Sources.tools.isDirectory) shipped + ours else shipped) {
            val r = Shell.run(listOf(Shell.bash!!, "-n", script.path))
            assertEquals("${script.name}: ${r.out}", 0, r.exit)
        }
    }

    private val inlineScripts: List<String> by lazy {
        Regex("""<script>([\s\S]*?)</script>""").findAll(File(Sources.assets, "terminal.html").readText()).map { it.groupValues[1] }.toList()
    }

    @Test
    fun theTerminalPageScriptsParse() {
        val node = Shell.which("node")
        assumeTrue("needs node", node != null)
        inlineScripts.forEachIndexed { i, js ->
            val f = File(tmp.root, "inline$i.js").apply { writeText(js) }
            val r = Shell.run(listOf(node!!, "--check", f.path))
            assertEquals("script #$i: ${r.out}", 0, r.exit)
        }
    }

    /** [js] with its string literals and comments blanked, so only the syntax is left. */
    private fun codeOnly(js: String): String {
        val out = StringBuilder()
        var i = 0
        while (i < js.length) {
            val c = js[i]
            when {
                js.startsWith("//", i) -> while (i < js.length && js[i] != '\n') i++
                js.startsWith("/*", i) -> i = js.indexOf("*/", i + 2).let { if (it < 0) js.length else it + 2 }
                c == '\'' || c == '"' || c == '`' -> {
                    var j = i + 1
                    while (j < js.length && js[j] != c) { if (js[j] == '\\') j++; j++ }
                    out.append("\"\""); i = j + 1
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }

    @Test
    fun theTerminalPageRunsOnTheAndroid8WebView() {
        // Chrome 69 (stock Android 8 WebView) cannot parse ?. or ??: the inline code must avoid them.
        inlineScripts.forEachIndexed { i, js ->
            val code = codeOnly(js)
            assertTrue("script #$i uses ?? ", !code.contains("??"))
            assertTrue("script #$i uses ?.", !Regex("""\?\.(?!\d)""").containsMatchIn(code))
        }
        for (name in listOf("xterm", "addon-fit", "addon-web-links", "addon-webgl")) {
            assertTrue("missing $name.legacy.min.js", File(Sources.assets, "$name.legacy.min.js").isFile)
            assertTrue("missing $name.min.js", File(Sources.assets, "$name.min.js").isFile)
        }
    }
}
