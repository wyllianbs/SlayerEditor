package com.slayereditor.app.engine.lsp

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject
import kotlin.concurrent.thread

/**
 * Runs one language server per language key, started on first use, and keeps the
 * open documents in sync (full-text sync, which every server supports).
 */
class LspManager(
    private val scope: CoroutineScope,
    /** Starts `command` (a shell command line) and returns the process. */
    private val startProcess: (command: String) -> Process,
    private val log: (String) -> Unit = {},
) {
    private class Server(
        val spec: LspServerSpec,
        val rootUri: String,
        val process: Process,
        val client: LspClient,
        val notificationJob: Job,
    ) {
        /** uri -> (version, text last sent). */
        val documents = HashMap<String, Pair<Int, String>>()
        var triggerCharacters: Set<String> = emptySet()
        var supportsCompletion = false
    }

    // One lock per server key: a server that takes a minute to initialize (Node starting
    // under proot) holds up only its own language, never the others.
    private val locks = java.util.concurrent.ConcurrentHashMap<String, Mutex>()
    private fun lockFor(key: String): Mutex = locks.getOrPut(key) { Mutex() }
    // Changed under the key's lock on IO threads; triggerCharacters() reads it from the UI thread.
    private val servers = java.util.concurrent.ConcurrentHashMap<String, Server>()
    /** Consecutive start failures per key; after [MAX_FAILURES] it stops retrying. */
    private val failures = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private val _diagnostics = MutableStateFlow<Map<String, List<LspDiagnostic>>>(emptyMap())
    /** Normalized document uri -> its current diagnostics. */
    val diagnostics: StateFlow<Map<String, List<LspDiagnostic>>> = _diagnostics.asStateFlow()

    private val _running = MutableStateFlow<Set<String>>(emptySet())
    val running: StateFlow<Set<String>> = _running.asStateFlow()

    /** Opens the document on the right server, or sends its new text. */
    suspend fun sync(spec: LspServerSpec, rootPath: String, uri: String, languageId: String, text: String) {
        lockFor(spec.key).withLock {
            val server = ensureServer(spec, rootPath) ?: return
            sendText(server, uri, languageId, text)
        }
    }

    suspend fun completion(key: String, uri: String, languageId: String, text: String, offset: Int): List<LspCompletion> {
        val server = lockFor(key).withLock {
            val s = servers[key] ?: return emptyList()
            if (!s.supportsCompletion) return emptyList() // e.g. Ruff only lints
            sendText(s, uri, languageId, text) // the editor may be ahead of the debounced sync
            s
        }
        val (line, character) = LspText.offsetToPosition(text, offset)
        val params = JSONObject()
            .put("textDocument", JSONObject().put("uri", uri))
            .put("position", JSONObject().put("line", line).put("character", character))
        val result = try {
            server.client.request("textDocument/completion", params, timeoutMs = 5_000)
        } catch (e: Exception) {
            log("completion failed: ${e.message}")
            return emptyList()
        }
        val items = when (result) {
            is JSONArray -> result
            is JSONObject -> result.optJSONArray("items") ?: JSONArray()
            else -> JSONArray()
        }
        var wordStart = offset
        while (wordStart > 0 && (text[wordStart - 1].isLetterOrDigit() || text[wordStart - 1] == '_')) wordStart--
        return parseCompletions(items, text, text.substring(wordStart, offset))
    }

    /** Characters after which the server offers completions (e.g. "." or "->"). */
    fun triggerCharacters(key: String): Set<String> = servers[key]?.triggerCharacters ?: emptySet()

    suspend fun close(key: String, uri: String) {
        lockFor(key).withLock {
            val server = servers[key] ?: return
            if (server.documents.remove(uri) != null) {
                server.client.notify("textDocument/didClose", JSONObject().put("textDocument", JSONObject().put("uri", uri)))
            }
            val normUri = LspText.normalizeUri(uri)
            _diagnostics.update { map -> map.filterKeys { !it.endsWith("|$normUri") } }
        }
    }

    suspend fun stop(key: String) {
        lockFor(key).withLock {
            stopLocked(key)
            failures.remove(key)
        }
    }

    suspend fun stopAll() {
        for (key in servers.keys.toList()) stop(key)
        failures.clear()
    }

    private suspend fun stopLocked(key: String) {
        val server = servers.remove(key) ?: return
        server.client.shutdown()
        server.client.close("stopped")
        server.notificationJob.cancel()
        server.process.destroy()
        forgetServer(server)
    }

    private fun sendText(server: Server, uri: String, languageId: String, text: String) {
        val document = server.documents[uri]
        if (document == null) {
            server.documents[uri] = 1 to text
            server.client.notify("textDocument/didOpen", JSONObject().put("textDocument", JSONObject()
                .put("uri", uri).put("languageId", languageId).put("version", 1).put("text", text)))
        } else if (document.second != text) {
            val version = document.first + 1
            server.documents[uri] = version to text
            server.client.notify("textDocument/didChange", JSONObject()
                .put("textDocument", JSONObject().put("uri", uri).put("version", version))
                .put("contentChanges", JSONArray().put(JSONObject().put("text", text))))
        }
    }

    private suspend fun ensureServer(spec: LspServerSpec, rootPath: String): Server? {
        val rootUri = LspText.uriForPath(rootPath)
        servers[spec.key]?.let { existing ->
            if (existing.spec == spec && existing.rootUri == rootUri && !existing.client.isClosed) return existing
            stopLocked(spec.key) // settings changed: restart with the new command/flags
        }
        if ((failures[spec.key] ?: 0) >= MAX_FAILURES) return null

        val process = try {
            startProcess(spec.command)
        } catch (e: Exception) {
            log("${spec.key}: cannot start '${spec.command}': ${e.message}")
            failures[spec.key] = (failures[spec.key] ?: 0) + 1
            return null
        }
        thread(name = "lsp-stderr", isDaemon = true) {
            try {
                process.errorStream.bufferedReader().forEachLine { log("${spec.key} stderr: $it") }
            } catch (_: Exception) {
            }
        }
        val client = LspClient(process.inputStream, process.outputStream) { log("${spec.key}: $it") }
        spec.initializationOptions.takeIf { it.isNotEmpty() }?.let { raw ->
            try {
                val opts = JSONObject(raw)
                val section = spec.settingsSection
                if (opts.has(section)) {
                    client.settings = opts
                } else {
                    client.settings = JSONObject().put(section, opts)
                }
            } catch (_: Exception) {}
        }
        val job = scope.launch {
            client.notifications.collect { (method, params) ->
                if (method == "textDocument/publishDiagnostics" && params != null) publishDiagnostics(spec.key, params)
            }
        }
        client.start()
        val server = Server(spec, rootUri, process, client, job)

        try {
            val result = client.request("initialize", initializeParams(spec, rootUri), timeoutMs = 60_000) as? JSONObject
            val completionProvider = result?.optJSONObject("capabilities")?.optJSONObject("completionProvider")
            server.supportsCompletion = completionProvider != null
            val trigger = completionProvider?.optJSONArray("triggerCharacters")
            server.triggerCharacters = buildSet { for (i in 0 until (trigger?.length() ?: 0)) add(trigger!!.getString(i)) }
            client.notify("initialized", JSONObject())
        } catch (e: Exception) {
            log("${spec.key}: initialize failed: ${e.message}")
            failures[spec.key] = (failures[spec.key] ?: 0) + 1
            client.close("initialize failed")
            job.cancel()
            process.destroy()
            return null
        }

        failures.remove(spec.key)
        servers[spec.key] = server
        _running.update { it + spec.key }
        client.onClosed = {
            // Crashed or exited on its own: drop it; the next sync starts a new one.
            scope.launch {
                lockFor(spec.key).withLock {
                    if (servers[spec.key] === server) {
                        servers.remove(spec.key)
                        failures[spec.key] = (failures[spec.key] ?: 0) + 1
                    }
                }
                job.cancel()
                forgetServer(server)
            }
        }
        return server
    }

    private fun forgetServer(server: Server) {
        val prefix = "${server.spec.key}|"
        _diagnostics.update { map -> map.filterKeys { !it.startsWith(prefix) } }
        _running.update { it - server.spec.key }
    }

    private fun initializeParams(spec: LspServerSpec, rootUri: String): JSONObject {
        val capabilities = JSONObject()
            .put("textDocument", JSONObject()
                .put("synchronization", JSONObject().put("didSave", false))
                .put("completion", JSONObject().put("completionItem", JSONObject()
                    .put("snippetSupport", false)
                    .put("documentationFormat", JSONArray().put("plaintext"))))
                .put("publishDiagnostics", JSONObject().put("relatedInformation", false)))
            .put("workspace", JSONObject().put("configuration", true).put("workspaceFolders", true))
        return JSONObject()
            // null: the server must not watch our PID, which it may not see inside proot.
            .put("processId", JSONObject.NULL)
            .put("clientInfo", JSONObject().put("name", "Slayer Editor"))
            .put("rootUri", rootUri)
            .put("workspaceFolders", JSONArray().put(JSONObject().put("uri", rootUri).put("name", "project")))
            .put("capabilities", capabilities)
            .apply {
                val userOpts = spec.initializationOptions.takeIf { it.isNotEmpty() }?.let {
                    try { JSONObject(it) } catch (_: Exception) { null }
                }
                if (userOpts != null) {
                    if (spec.fallbackFlags.isNotEmpty()) {
                        userOpts.put("fallbackFlags", JSONArray(spec.fallbackFlags))
                    }
                    put("initializationOptions", userOpts)
                } else if (spec.fallbackFlags.isNotEmpty()) {
                    put("initializationOptions", JSONObject().put("fallbackFlags", JSONArray(spec.fallbackFlags)))
                }
            }
    }

    /** Diagnostics merged across all servers for each URI. */
    val mergedDiagnostics: StateFlow<Map<String, List<LspDiagnostic>>> =
        _diagnostics.map { raw ->
            val merged = HashMap<String, MutableList<LspDiagnostic>>()
            val seen = HashSet<Triple<String, Long, String>>()
            for ((compositeKey, list) in raw) {
                val uri = compositeKey.substringAfter('|', compositeKey)
                val existing = merged.getOrPut(uri) { mutableListOf() }
                for (d in list) {
                    // The same problem reported by two servers (pylsp + Pyright) shows once.
                    if (seen.add(Triple(uri, (d.startLine.toLong() shl 32) or d.startChar.toLong(), d.message))) existing.add(d)
                }
            }
            merged.mapValues { it.value.toList() }
        }.flowOn(kotlinx.coroutines.Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, emptyMap())

    private fun publishDiagnostics(serverKey: String, params: JSONObject) {
        val uri = LspText.normalizeUri(params.optString("uri"))
        val array = params.optJSONArray("diagnostics") ?: JSONArray()
        val list = (0 until array.length()).mapNotNull { i ->
            val d = array.optJSONObject(i) ?: return@mapNotNull null
            val range = d.optJSONObject("range") ?: return@mapNotNull null
            val start = range.optJSONObject("start") ?: return@mapNotNull null
            val end = range.optJSONObject("end") ?: start
            LspDiagnostic(
                startLine = start.optInt("line"),
                startChar = start.optInt("character"),
                endLine = end.optInt("line"),
                endChar = end.optInt("character"),
                severity = d.optInt("severity", 1),
                message = d.optString("message"),
                source = d.optString("source").takeIf { it.isNotEmpty() },
            )
        }
        _diagnostics.update { it + ("$serverKey|$uri" to list) }
    }

    private fun parseCompletions(items: JSONArray, text: String, prefix: String): List<LspCompletion> {
        val parsed = (0 until items.length()).mapNotNull { i ->
            val item = items.optJSONObject(i) ?: return@mapNotNull null
            val label = item.optString("label").trim()
            if (label.isEmpty()) return@mapNotNull null
            val edit = item.optJSONObject("textEdit")
            // TextEdit has "range"; InsertReplaceEdit has "insert"/"replace".
            val editRange = edit?.optJSONObject("range") ?: edit?.optJSONObject("replace")
            val start = editRange?.optJSONObject("start")
            val insert = edit?.optString("newText")?.takeIf { it.isNotEmpty() }
                ?: item.optString("insertText").takeIf { it.isNotEmpty() }
                ?: label
            val plain = if (item.optInt("insertTextFormat", 1) == 2) stripSnippet(insert) else insert
            val filter = item.optString("filterText").trim().ifEmpty { label }
            // Servers rank loosely (clangd puts PRIb16... before printf for "pri"):
            // exact-case prefix matches first, then case-insensitive, then the rest.
            val rank = when {
                prefix.isEmpty() || filter.startsWith(prefix) -> 0
                filter.startsWith(prefix, ignoreCase = true) -> 1
                else -> 2
            }
            Triple(
                rank to item.optString("sortText", label),
                LspCompletion(
                    label = label,
                    insertText = plain,
                    detail = item.optString("detail").takeIf { it.isNotEmpty() },
                    replaceStart = start?.let { LspText.positionToOffset(text, it.optInt("line"), it.optInt("character")) },
                ),
                Unit,
            )
        }
        return parsed
            .sortedWith(compareBy<Triple<Pair<Int, String>, LspCompletion, Unit>> { it.first.first }.thenBy { it.first.second })
            .map { it.second }
            .take(MAX_COMPLETIONS)
    }

    /**
     * A snippet as the plain text it inserts: "print(${1:value})$0" -> "print(value)".
     * Placeholders may nest ("${1:f(${2:x})}"), a choice keeps its first option
     * ("${1|a,b|}" -> "a"), tab stops and variables vanish and "\$", "\}", "\\" are literal.
     */
    private fun stripSnippet(snippet: String): String {
        val out = StringBuilder()
        var i = 0
        // Parses from i up to a closing '}' at this level (or the end) and returns the text.
        fun body(stopAtBrace: Boolean): String {
            val sb = StringBuilder()
            while (i < snippet.length) {
                val c = snippet[i]
                when {
                    c == '\\' && i + 1 < snippet.length && snippet[i + 1] in "$}\\|," -> { sb.append(snippet[i + 1]); i += 2 }
                    c == '}' && stopAtBrace -> return sb.toString()
                    c == '$' && i + 1 < snippet.length && snippet[i + 1].isDigit() -> {
                        i++
                        while (i < snippet.length && snippet[i].isDigit()) i++
                    }
                    c == '$' && i + 1 < snippet.length && snippet[i + 1] == '{' -> {
                        i += 2
                        while (i < snippet.length && (snippet[i].isLetterOrDigit() || snippet[i] == '_')) i++
                        when {
                            i < snippet.length && snippet[i] == ':' -> { i++; sb.append(body(stopAtBrace = true)); i++ }
                            i < snippet.length && snippet[i] == '|' -> {
                                i++
                                val first = StringBuilder()
                                while (i < snippet.length && snippet[i] != ',' && snippet[i] != '|') { first.append(snippet[i]); i++ }
                                while (i < snippet.length && snippet[i] != '}') i++
                                i++
                                sb.append(first)
                            }
                            else -> { while (i < snippet.length && snippet[i] != '}') i++; i++ }
                        }
                    }
                    else -> { sb.append(c); i++ }
                }
            }
            return sb.toString()
        }
        out.append(body(stopAtBrace = false))
        return out.toString()
    }

    private companion object {
        const val MAX_FAILURES = 3
        const val MAX_COMPLETIONS = 50
    }
}
