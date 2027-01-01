package com.slayereditor.app.engine.lsp

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread

class LspException(message: String) : Exception(message)

/**
 * JSON-RPC over stdio (Content-Length framing) with one language server.
 * Plain JVM: the server process is created by the caller (inside proot on the device).
 */
class LspClient(
    private val input: InputStream,
    private val output: OutputStream,
    private val log: (String) -> Unit = {},
) {
    var settings: JSONObject? = null
    private val nextId = AtomicInteger(1)
    private val pending = ConcurrentHashMap<Int, CompletableDeferred<Any?>>()
    private val writeLock = Any()

    // Under a burst the oldest are dropped, not the newest: diagnostics for a file are
    // replaced by each new report, so the latest one is the one that must get through.
    private val _notifications = MutableSharedFlow<Pair<String, JSONObject?>>(
        extraBufferCapacity = 256,
        onBufferOverflow = kotlinx.coroutines.channels.BufferOverflow.DROP_OLDEST,
    )

    // Answers to the server's own requests are written from here, never from the reader
    // thread: if that thread blocked on a full pipe while the server blocked writing to
    // us, neither would ever move again.
    private val replies = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread(r, "lsp-replies").apply { isDaemon = true }
    }
    val notifications: SharedFlow<Pair<String, JSONObject?>> = _notifications.asSharedFlow()

    @Volatile var isClosed = false
        private set
    var onClosed: (() -> Unit)? = null

    fun start() {
        thread(name = "lsp-reader", isDaemon = true) { readLoop() }
    }

    suspend fun request(method: String, params: Any?, timeoutMs: Long = 10_000): Any? {
        if (isClosed) throw LspException("server closed")
        val id = nextId.getAndIncrement()
        val deferred = CompletableDeferred<Any?>()
        pending[id] = deferred
        send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("method", method).apply {
            if (params != null) put("params", params)
        })
        try {
            return withTimeout(timeoutMs) { deferred.await() }
        } finally {
            pending.remove(id)
        }
    }

    fun notify(method: String, params: Any?) {
        if (isClosed) return
        send(JSONObject().put("jsonrpc", "2.0").put("method", method).apply {
            if (params != null) put("params", params)
        })
    }

    /** Polite shutdown; the caller destroys the process afterwards. */
    suspend fun shutdown() {
        try {
            request("shutdown", null, timeoutMs = 2_000)
            notify("exit", null)
        } catch (_: Exception) {
        }
    }

    private fun send(message: JSONObject) {
        val body = message.toString().toByteArray(Charsets.UTF_8)
        try {
            synchronized(writeLock) {
                output.write("Content-Length: ${body.size}\r\n\r\n".toByteArray(Charsets.US_ASCII))
                output.write(body)
                output.flush()
            }
        } catch (e: Exception) {
            close("write failed: ${e.message}")
        }
    }

    private fun readLoop() {
        val stream = BufferedInputStream(input)
        try {
            while (true) {
                val length = readHeaders(stream) ?: break
                // A broken server must not make us allocate gigabytes.
                if (length > MAX_MESSAGE_BYTES) throw LspException("message too large: $length bytes")
                val body = ByteArray(length)
                var read = 0
                while (read < length) {
                    val n = stream.read(body, read, length - read)
                    if (n < 0) throw LspException("EOF in message body")
                    read += n
                }
                handle(JSONObject(String(body, Charsets.UTF_8)))
            }
        } catch (e: Exception) {
            log("reader stopped: ${e.message}")
        } finally {
            close("server output closed")
        }
    }

    /** Returns the Content-Length of the next message, or null at end of stream. */
    private fun readHeaders(stream: InputStream): Int? {
        var length = -1
        while (true) {
            val line = readLine(stream) ?: return null
            if (line.isEmpty()) {
                if (length >= 0) return length
                continue // tolerate stray blank lines
            }
            val colon = line.indexOf(':')
            if (colon > 0 && line.substring(0, colon).trim().equals("Content-Length", ignoreCase = true)) {
                length = line.substring(colon + 1).trim().toInt()
            }
        }
    }

    private fun readLine(stream: InputStream): String? {
        val buf = ByteArrayOutputStream()
        while (true) {
            val b = stream.read()
            if (b < 0) return if (buf.size() == 0) null else buf.toString("US-ASCII")
            if (b == '\n'.code) return buf.toString("US-ASCII").trimEnd('\r')
            buf.write(b)
        }
    }

    private fun handle(message: JSONObject) {
        val method = message.optString("method", "")
        val hasId = message.has("id") && !message.isNull("id")
        when {
            method.isEmpty() && hasId -> {
                val deferred = pending[message.optInt("id")] ?: return
                if (message.has("error")) {
                    val error = message.optJSONObject("error")
                    deferred.completeExceptionally(LspException(error?.optString("message") ?: "error"))
                } else {
                    deferred.complete(message.opt("result"))
                }
            }
            hasId -> {
                val id = message.get("id")
                val params = message.optJSONObject("params")
                try { replies.execute { answerServerRequest(id, method, params) } } catch (_: Exception) {}
            }
            else -> _notifications.tryEmit(method to message.optJSONObject("params"))
        }
    }

    /** Minimal answers so servers that ask the client things keep working. */
    private fun answerServerRequest(id: Any, method: String, params: JSONObject?) {
        val result: Any = when (method) {
            "workspace/configuration" -> JSONArray().apply {
                val items = params?.optJSONArray("items")
                val cfg = settings
                repeat(items?.length() ?: 0) { i ->
                    val section = items?.optJSONObject(i)?.optString("section", "") ?: ""
                    if (cfg != null && section.isNotEmpty() && cfg.has(section)) {
                        put(cfg.opt(section))
                    } else if (cfg != null && section.isEmpty()) {
                        put(cfg)
                    } else {
                        put(JSONObject())
                    }
                }
            }
            "workspace/workspaceFolders" -> JSONObject.NULL
            // The editor applies no edits from a server; say so as the protocol expects.
            "workspace/applyEdit" -> JSONObject().put("applied", false).put("failureReason", "not supported by Slayer Editor")
            else -> JSONObject.NULL // window/workDoneProgress/create, client/registerCapability, ...
        }
        send(JSONObject().put("jsonrpc", "2.0").put("id", id).put("result", result))
    }

    private val closing = java.util.concurrent.atomic.AtomicBoolean(false)

    fun close(reason: String) {
        // The reader thread and a failed write can close at the same moment: only one goes on.
        if (!closing.compareAndSet(false, true)) return
        isClosed = true
        log("closed: $reason")
        pending.values.forEach { it.completeExceptionally(LspException(reason)) }
        pending.clear()
        replies.shutdown()
        onClosed?.invoke()
    }

    private companion object {
        const val MAX_MESSAGE_BYTES = 64 * 1024 * 1024
    }
}
