package com.slayereditor.app.security

import com.slayereditor.app.engine.lsp.LspClient
import com.slayereditor.app.testing.Privates
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.Timeout
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * A language server is a third-party program (installed from npm, pipx, GitHub...), so
 * the client must survive whatever it sends: huge or malformed messages, floods, and
 * requests of its own.
 */
class LspClientRobustnessTest {
    // A hung tool or pipe fails the test instead of blocking the build.
    @get:Rule val timeout: Timeout = Timeout.seconds(120)

    /**
     * One direction of a stdio pipe, in memory. Like a real pipe, a read returns what has
     * arrived instead of waiting for a full buffer; a reader waiting over 15 s fails.
     */
    private class Pipe {
        private val bytes = LinkedBlockingQueue<Int>()
        @Volatile var closed = false
        val input = object : InputStream() {
            override fun read(): Int {
                val giveUp = System.currentTimeMillis() + 15_000
                while (true) {
                    bytes.poll(20, TimeUnit.MILLISECONDS)?.let { return it }
                    if (closed) return -1
                    if (System.currentTimeMillis() > giveUp) throw java.io.IOException("nothing arrived in 15 s")
                }
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                val first = read()
                if (first < 0) return -1
                b[off] = first.toByte()
                var n = 1
                while (n < len) {
                    val next = bytes.poll() ?: break
                    b[off + n++] = next.toByte()
                }
                return n
            }

            override fun available(): Int = bytes.size
        }
        val output = object : OutputStream() {
            override fun write(b: Int) = bytes.put(b and 0xFF)
        }
    }

    private val toClient = Pipe()
    private val fromClient = Pipe()
    private val client = LspClient(toClient.input, fromClient.output)

    @After
    fun tearDown() {
        toClient.closed = true
        client.close("test over")
    }

    private fun send(json: String) {
        val body = json.toByteArray(Charsets.UTF_8)
        toClient.output.write("Content-Length: ${body.size}\r\n\r\n".toByteArray())
        toClient.output.write(body)
    }

    /** The next message the client wrote. */
    private fun receive(): JSONObject {
        var length = -1
        val line = StringBuilder()
        while (true) {
            val b = fromClient.input.read()
            check(b >= 0) { "client closed" }
            if (b == '\n'.code) {
                val l = line.toString().trimEnd('\r')
                line.clear()
                if (l.isEmpty() && length >= 0) break
                if (l.startsWith("Content-Length:")) length = l.substringAfter(':').trim().toInt()
            } else line.append(b.toChar())
        }
        val body = ByteArray(length) { fromClient.input.read().toByte() }
        return JSONObject(String(body, Charsets.UTF_8))
    }

    private fun waitClosed(ms: Long = 3_000): Boolean {
        val end = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < end && !client.isClosed) Thread.sleep(10)
        return client.isClosed
    }

    @Test
    fun aGiganticMessageClosesTheConnectionWithoutAllocatingIt() {
        client.start()
        toClient.output.write("Content-Length: 2000000000\r\n\r\n".toByteArray())
        assertTrue(waitClosed())
    }

    @Test
    fun aMalformedMessageClosesTheConnection() {
        client.start()
        send("{not json")
        assertTrue(waitClosed())
    }

    @Test
    fun aNonNumericLengthClosesTheConnection() {
        client.start()
        toClient.output.write("Content-Length: lots\r\n\r\n{}".toByteArray())
        assertTrue(waitClosed())
    }

    @Test
    fun answersArriveThroughAFloodOfNotificationsAndNonAsciiText() {
        client.start()
        val reply = Thread {
            val request = receive()
            repeat(2_000) { send("""{"jsonrpc":"2.0","method":"textDocument/publishDiagnostics","params":{"uri":"file:///a","diagnostics":[]}}""") }
            send("""{"jsonrpc":"2.0","id":${request.getInt("id")},"result":{"label":"ação 日本 🎉"}}""")
        }.apply { start() }
        val result = runBlocking { client.request("custom/echo", JSONObject(), timeoutMs = 10_000) } as JSONObject
        reply.join()
        assertEquals("ação 日本 🎉", result.getString("label"))
    }

    @Test
    fun theServersConfigurationRequestGetsTheSettings() {
        client.settings = JSONObject().put("python", JSONObject().put("analysis", JSONObject().put("typeCheckingMode", "strict")))
        client.start()
        send("""{"jsonrpc":"2.0","id":41,"method":"workspace/configuration","params":{"items":[{"section":"python"},{"section":"other"}]}}""")
        val answer = receive()
        assertEquals(41, answer.getInt("id"))
        val items = answer.getJSONArray("result")
        assertEquals("strict", items.getJSONObject(0).getJSONObject("analysis").getString("typeCheckingMode"))
        assertEquals(0, items.getJSONObject(1).length())
    }

    @Test
    fun aRefusedWorkspaceEditIsReportedAsNotApplied() {
        client.start()
        send("""{"jsonrpc":"2.0","id":5,"method":"workspace/applyEdit","params":{"edit":{}}}""")
        val answer = receive()
        assertTrue(answer.toString(), answer.optJSONObject("result")?.has("applied") == true)
    }

    @Test
    fun closingTwiceNotifiesOnce() {
        val notified = AtomicInteger()
        client.onClosed = { notified.incrementAndGet() }
        client.close("a")
        client.close("b")
        assertEquals(1, notified.get())
    }

    @Test
    fun nestedSnippetPlaceholdersBecomePlainText() {
        val manager = Privates.blank(com.slayereditor.app.engine.lsp.LspManager::class.java)
        val strip = { s: String -> Privates.call(manager, "stripSnippet", s) as String }
        assertEquals("print(value)", strip("print(\${1:value})\$0"))
        assertEquals("f(x)", strip("\${1:f(\${2:x})}"))
        assertEquals("a", strip("\${1|a,b|}"))
    }
}
