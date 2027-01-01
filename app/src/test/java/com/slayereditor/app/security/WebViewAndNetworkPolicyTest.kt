package com.slayereditor.app.security

import com.slayereditor.app.engine.AppStrings
import com.slayereditor.app.engine.LinuxEnvironmentManager
import com.slayereditor.app.testing.Fakes
import com.slayereditor.app.testing.Privates
import com.slayereditor.app.testing.Sources
import com.sun.net.httpserver.HttpServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.net.InetSocketAddress
import java.security.MessageDigest
import java.util.Locale

/**
 * The terminal's WebView runs a page that can type into the shell (TerminalBridge), and
 * the Debian image comes from the network: the page must stay the bundled one, the
 * bridge small and reviewed, every download over HTTPS and every image checked.
 */
class WebViewAndNetworkPolicyTest {
    @get:Rule val tmp = TemporaryFolder()

    private val panel = Sources.kt("ui/terminal/TerminalPanel.kt")
    private val page = File(Sources.assets, "terminal.html").readText()

    // ── WebView ──

    @Test
    fun theWebViewOnlyEverShowsTheBundledPage() {
        assertTrue(panel.contains("settings.allowFileAccess = false"))
        assertTrue(Regex("""shouldOverrideUrlLoading\([^)]*\)[^=]*:\s*Boolean\s*=\s*true""", RegexOption.DOT_MATCHES_ALL).containsMatchIn(panel))
        val loads = Regex("""loadUrl\("([^"]*)"\)""").findAll(panel).map { it.groupValues[1] }.toList()
        assertEquals(listOf("file:///android_asset/terminal.html"), loads)
        for (forbidden in listOf(
            "allowUniversalAccessFromFileURLs = true", "allowFileAccessFromFileURLs = true",
            "setWebContentsDebuggingEnabled(true)", "loadDataWithBaseURL", "mixedContentMode",
        )) {
            assertTrue("TerminalPanel must not use $forbidden", forbidden !in panel)
        }
    }

    @Test
    fun theBridgeExposesOnlyTheReviewedMethods() {
        val methods = Regex("""@JavascriptInterface\s+fun\s+(\w+)""").findAll(panel).map { it.groupValues[1] }.toSet()
        assertEquals(setOf("onInput", "onResize", "openLink", "onFontSize", "copySelection", "haptic", "onReady"), methods)
        assertEquals(1, Regex("""addJavascriptInterface\(""").findAll(panel).count())
        val openLink = panel.substringAfter("fun openLink(").substringBefore("@JavascriptInterface")
        assertTrue("links open only for http(s)", openLink.contains("uri.scheme != \"http\" && uri.scheme != \"https\""))
    }

    @Test
    fun thePageLoadsNothingFromOutside() {
        assertTrue(Regex("""(src|href)\s*=\s*["']\s*(https?:)?//""", RegexOption.IGNORE_CASE).find(page) == null)
        assertTrue("no innerHTML with page data", !page.contains("innerHTML"))
        assertTrue("no eval", !Regex("""\beval\s*\(""").containsMatchIn(page))
        // The one dynamic code: the syntax probe that picks the legacy bundles.
        assertEquals(1, Regex("""new Function\(""").findAll(page).count())
    }

    @Test
    fun pastingGoesThroughTheTerminalsBracketedPaste() {
        val paste = panel.substringAfter("onPasteClick = {").substringBefore("onCopyClick")
        assertTrue("Paste must go through xterm.js paste() (bracketed paste), not sendInput(clip)", !paste.contains("sendInput(clip)"))
    }

    // ── Network ──

    @Test
    fun everyHardcodedUrlIsHttpsExceptTheSignedAptMirror() {
        val urls = Regex("""http://[^\s"'<>)]+""")
        val texts = Sources.kotlin.map { it.first to it.second } +
            Sources.assets.listFiles { f -> f.extension in setOf("sh", "html") }!!.map { it.path to it.readText() }
        val plain = texts.flatMap { (path, text) -> urls.findAll(text).map { "$path: ${it.value}" } }
            .filterNot { "http://deb.debian.org/" in it } // apt verifies every package against the Debian keyring
        assertEquals(emptyList<String>(), plain)
    }

    private lateinit var server: HttpServer
    private lateinit var linux: LinuxEnvironmentManager
    private val pages = mutableMapOf<String, Pair<Int, String>>()
    /** Paths that answer 503 that many times; [down]: a prefix whose connections are cut. */
    private val failures = mutableMapOf<String, Int>()
    private var down: String? = null
    /** The official server answers 429 after this many requests. */
    private var limit = Int.MAX_VALUE

    @Before
    fun startServer() {
        val env = Fakes.Env(tmp.newFolder())
        linux = LinuxEnvironmentManager(env.app, AppStrings(env.app) { "system" })
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { ex ->
            val path = ex.requestURI.path
            requests += path
            if (down?.let { path.startsWith(it) } == true) { ex.close(); return@createContext }
            if (path.startsWith("/o/") && requests.count { it.startsWith("/o/") } > limit) {
                ex.sendResponseHeaders(429, -1); ex.close(); return@createContext
            }
            val left = failures[path] ?: 0
            if (left > 0) failures[path] = left - 1
            val (code, body) = if (left > 0) 503 to "busy" else pages[path] ?: (404 to "missing")
            val bytes = body.toByteArray()
            ex.sendResponseHeaders(code, bytes.size.toLong())
            ex.responseBody.use { it.write(bytes) }
        }
        server.start()
    }

    @After
    fun stopServer() = server.stop(0)

    private fun url(path: String) = "http://127.0.0.1:${server.address.port}$path"

    // ── The Debian image: official server at /o/, mirror at /m/ ──

    private val requests = java.util.Collections.synchronizedList(mutableListOf<String>())
    private val said = mutableListOf<String>()

    private fun sha(text: String) = MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    private fun image(name: String) = name.repeat(600) // more than the 1000 bytes of the shortest download accepted

    /** [server] ("o" or "m") lists [dates], each with the image "[content] date" and the matching sums. */
    private fun publish(server: String, vararg dates: String, content: String = "debian") {
        val dir = "/$server/images/debian/trixie/arm64/default/"
        pages[dir] = 200 to dates.joinToString("") { "<a href=\"$it/\">x</a>" }
        for (d in dates) {
            pages["$dir$d/rootfs.tar.xz"] = 200 to image("$content $d")
            pages["$dir$d/SHA256SUMS"] = 200 to "${"0".repeat(64)}  meta.tar.xz\n${sha(image("$content $d")).uppercase()} *rootfs.tar.xz\n"
        }
    }
    private fun sums(server: String, date: String) = "/$server/images/debian/trixie/arm64/default/$date/SHA256SUMS"

    /** Runs the download as a device in China (mirror first): the result, and the image it kept. */
    private fun download(locale: Locale = Locale.CHINA): Pair<String, String?> {
        val saved = Locale.getDefault()
        val dest = File(tmp.root, "rootfs.tar.xz").apply { delete() }
        linux.officialImages = url("/o/"); linux.asianMirror = url("/m/"); linux.checksumRetryMs = 1
        requests.clear(); said.clear()
        try {
            Locale.setDefault(locale)
            val say: (String) -> Unit = { said += it }
            return Privates.call(linux, "downloadRootfs", "arm64", dest, say).toString() to dest.takeIf { it.exists() }?.readText()
        } finally {
            Locale.setDefault(saved)
        }
    }
    private fun imagesFrom(server: String) = requests.count { it.startsWith("/$server/") && it.endsWith("rootfs.tar.xz") }

    @Test
    fun anImageInTheOfficialListIsDownloadedFromTheMirror() {
        publish("o", D3, D2); publish("m", D3, D2)
        assertEquals("OK" to image("debian $D3"), download())
        assertEquals(1, imagesFrom("m")); assertEquals(0, imagesFrom("o"))
        assertTrue("the mirror's own list is not even read", requests.none { it.startsWith("/m/") && it.endsWith("SHA256SUMS") })
        assertTrue("the sum comes before the image", requests.indexOf(sums("o", D3)) < requests.indexOfFirst { it.endsWith("rootfs.tar.xz") })
    }

    @Test
    fun aDateTheOfficialServerDoesNotHaveIsRefusedEvenWithAMatchingList() {
        publish("o", D2); publish("m", FAKE, D2, content = "debian")
        assertEquals("OK" to image("debian $D2"), download())
        assertTrue("the made-up image was downloaded", requests.none { FAKE in it && it.endsWith("rootfs.tar.xz") })
        // The same when the official server lists the date without a root file system.
        publish("m", FAKE); pages[sums("o", FAKE)] = 200 to "${"1".repeat(64)}  rootfs.tar.xz.asc\nnot a checksum line\n"
        assertEquals("OK" to image("debian $D2"), download())
        assertEquals("from the official server", 0, imagesFrom("m"))
    }

    @Test
    fun aMirrorCannotFloodTheOfficialServerWithMadeUpDates() {
        publish("o", D3)
        publish("m", *Array(2000) { "2099%02d%02d_%02d:24".format(it / 672 + 1, it / 24 % 28 + 1, it % 24) })
        // As a server that limits requests: from the 30th on, 429.
        limit = 30
        assertEquals("OK" to image("debian $D3"), download())
        assertEquals("images from the mirror", 0, imagesFrom("m"))
        val asked = requests.count { it.startsWith("/o/") }
        assertTrue("$asked requests to the official server", asked <= 15)
    }

    @Test
    fun anImageChangedByTheMirrorIsDiscarded() {
        publish("o", D3); publish("m", D3, content = "changed")
        assertEquals("OK" to image("debian $D3"), download())
        assertEquals(1, imagesFrom("m")); assertEquals(1, imagesFrom("o"))
    }

    @Test
    fun aMirrorBehindTheOfficialServerStillInstalls() {
        // One date in common: from the mirror. None: from the official server.
        publish("o", D3, D2); publish("m", D2, D1)
        assertEquals("OK" to image("debian $D2"), download())
        assertEquals(0, imagesFrom("o"))
        pages.clear(); publish("o", D3); publish("m", D2, D1)
        assertEquals("OK" to image("debian $D3"), download())
        assertEquals(0, imagesFrom("m"))
    }

    @Test
    fun theMirrorsListIsUsedOnlyWhenTheOfficialServerDoesNotAnswer() {
        publish("m", D3); down = "/o/"
        assertEquals("OK" to image("debian $D3"), download())
        assertEquals("OK" to image("debian $D3"), download(Locale.US))
        // Tried three times, and not waited for again on the next date.
        down = null; publish("m", D3, D2); failures[sums("o", D3)] = 1000
        pages["/m/images/debian/trixie/arm64/default/$D3/rootfs.tar.xz"] = 200 to image("damaged")
        assertEquals("OK" to image("debian $D2"), download())
        assertEquals(List(3) { sums("o", D3) }, requests.filter { it.startsWith("/o/") && it.endsWith("SHA256SUMS") })
    }

    @Test
    fun aServerErrorThatPassesDoesNotStopTheInstall() {
        publish("o", D3)
        download(Locale.US)
        val messages = said.size
        failures[sums("o", D3)] = 2
        assertEquals("OK" to image("debian $D3"), download(Locale.US))
        assertEquals("each new try is shown", messages + 2, said.size)
    }

    @Test
    fun withoutAnyListNothingIsDownloaded() {
        publish("o", D3); publish("m", D3)
        failures[sums("o", D3)] = 1000; failures[sums("m", D3)] = 1000
        assertEquals("NO_CHECKSUM" to null, download())
        assertEquals("images requested", 0, imagesFrom("m") + imagesFrom("o"))
        assertEquals("NO_CHECKSUM" to null, download(Locale.US))
        assertEquals("images requested", 0, imagesFrom("m") + imagesFrom("o"))
    }

    @Test
    fun theUserIsToldWhyAndTheInstalledDebianIsNotTouched() {
        val src = Sources.kt("engine/LinuxEnvironmentManager.kt")
        val image = src.substringAfter("private fun downloadImage(").substringBefore("private fun installImage(")
        assertTrue("ImageResult.NO_CHECKSUM) R.string.term_error_no_checksum" in image)
        assertTrue("downloading must not touch the system", "rootfsDir" !in image && "installFlag" !in image)
        assertTrue("unverified" !in src)
    }

    @Test
    fun theDigestMatchesTheStandardSha256() {
        val f = tmp.newFile("blob").apply { writeBytes(ByteArray(300_000) { (it * 31).toByte() }) }
        val want = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }
        assertEquals(want, Privates.call(linux, "sha256", f))
    }

    @Test
    fun buildDatesAreReadFromTheMirrorListingNewestFirst() {
        pages["/images/"] = 200 to """<a href="20261101_05%3A24/">x</a> <a href="20261103_05:24/">y</a> <a href="junk/">z</a>"""
        @Suppress("UNCHECKED_CAST")
        val dates = Privates.call(linux, "fetchAvailableDates", url("/images/")) as List<String>
        assertEquals(listOf("20261103_05:24", "20261101_05:24"), dates)
    }

    @Test
    fun mirrorsArePickedByRegionWithTheOfficialOneAsFallback() {
        val saved = Locale.getDefault()
        try {
            fun hosts(): List<String> {
                @Suppress("UNCHECKED_CAST")
                val mirrors = Privates.call(linux, "getMirrors", "arm64") as List<Any>
                return mirrors.map { java.net.URI(Privates.get(it, "baseUrl") as String).host }
            }
            Locale.setDefault(Locale.CHINA)
            assertEquals(listOf("mirrors.tuna.tsinghua.edu.cn", "images.linuxcontainers.org"), hosts())
            Locale.setDefault(Locale.US)
            assertEquals("images.linuxcontainers.org", hosts().first())
            hosts().forEach { assertTrue(it, it.isNotEmpty()) }
        } finally {
            Locale.setDefault(saved)
        }
    }

    private companion object {
        const val D1 = "20261101_05:24"; const val D2 = "20261102_05:24"; const val D3 = "20261103_05:24"
        const val FAKE = "20991231_05:24"
    }
}
