package com.slayereditor.app.engine

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch

/** A piece of terminal output. [seq] increases across all sessions. */
data class TerminalChunk(val sessionId: Int, val seq: Long, val text: String)

/** Everything written so far to each session, up to (and including) chunk [seq]. */
data class TerminalSnapshot(val seq: Long, val histories: Map<Int, String>)

/**
 * Owns the terminal sessions (one per tab) and their output history.
 *
 * The history lets a new terminal view (after a dock move or an activity
 * recreation) redraw every tab: it takes a [snapshot] and then applies only the
 * live [events] with a larger seq, so nothing is lost or written twice.
 */
class TerminalHub(private val scope: CoroutineScope, private val strings: AppStrings) {
    private val lock = Any()
    private val sessions = LinkedHashMap<Int, TerminalManager>()
    private val histories = HashMap<Int, StringBuilder>()
    private val collectors = HashMap<Int, Job>()
    private var nextId = 1
    private var seq = 0L

    private val _events = MutableSharedFlow<TerminalChunk>(extraBufferCapacity = 4096)
    val events: SharedFlow<TerminalChunk> = _events.asSharedFlow()

    fun open(): TerminalManager {
        val session = synchronized(lock) {
            val s = TerminalManager(nextId++, strings)
            sessions[s.id] = s
            histories[s.id] = StringBuilder()
            s
        }
        // Suspending emit: a flood of output (e.g. `yes`) backs up into the PTY
        // instead of dropping chunks.
        val job = scope.launch {
            session.output.collect { text -> record(session.id, text)?.let { _events.emit(it) } }
        }
        synchronized(lock) { collectors[session.id] = job }
        return session
    }

    fun close(id: Int) {
        // Tabs open on the main thread and close on an IO thread: all maps under the lock.
        val (session, job) = synchronized(lock) {
            histories.remove(id)
            sessions.remove(id) to collectors.remove(id)
        }
        job?.cancel()
        session?.stop()
    }

    operator fun get(id: Int): TerminalManager? = synchronized(lock) { sessions[id] }

    fun contains(id: Int): Boolean = synchronized(lock) { id in sessions }

    fun all(): List<TerminalManager> = synchronized(lock) { sessions.values.toList() }

    /** App messages (">>> ..."), written straight into a session's view. */
    fun append(id: Int, text: String) {
        record(id, text)?.let { _events.tryEmit(it) }
    }

    fun snapshot(): TerminalSnapshot = synchronized(lock) {
        TerminalSnapshot(seq, histories.mapValues { it.value.toString() })
    }

    private fun record(id: Int, text: String): TerminalChunk? = synchronized(lock) {
        val history = histories[id] ?: return null
        history.append(text)
        if (history.length > MAX_HISTORY) {
            // Cut at a line break so the replay does not start mid escape sequence.
            var cut = history.length - TRIMMED_HISTORY
            val nl = history.indexOf("\n", cut)
            if (nl in cut until cut + 4096) cut = nl + 1
            history.delete(0, cut)
        }
        TerminalChunk(id, ++seq, text)
    }

    private companion object {
        const val MAX_HISTORY = 256 * 1024
        const val TRIMMED_HISTORY = 192 * 1024
    }
}
