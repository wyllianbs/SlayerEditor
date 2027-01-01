package com.slayereditor.app.engine

import com.slayereditor.app.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CodingErrorAction

/**
 * One terminal session: a process attached to its own PTY. Each terminal tab owns
 * one instance. (The class keeps this name because the JNI symbols depend on it.)
 */
class TerminalManager(val id: Int, private val strings: AppStrings) {
    @Volatile private var ptyFd: Int = -1
    @Volatile private var pid: Int = -1
    // Last size the terminal view reported. Kept even while no process exists, so a
    // shell started later (first install, restart) begins with the right size.
    @Volatile private var cols: Int = 80
    @Volatile private var rows: Int = 24

    private val _output = MutableSharedFlow<String>(extraBufferCapacity = 256)
    val output = _output.asSharedFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val nativeLoaded: Boolean

    // Every write of this session goes through one thread, in order: keys typed fast (or a
    // paste then a key) reach the shell as typed, and a full tty buffer (a program that is
    // not reading) holds that one thread instead of piling up the shared IO pool.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val writer = Dispatchers.IO.limitedParallelism(1)
    private val writes = CoroutineScope(SupervisorJob() + writer)

    init {
        nativeLoaded = try {
            System.loadLibrary("slayer_native")
            true
        } catch (e: UnsatisfiedLinkError) {
            android.util.Log.e("TerminalManager", "Failed to load libslayer_native.so", e)
            false
        }
    }

    /** Starts the process and returns only when it exits (or is stopped). */
    suspend fun startShell(
        cmd: String,
        args: Array<String>,
        env: Map<String, String> = emptyMap(),
    ) = withContext(Dispatchers.IO) {
        if (!nativeLoaded) {
            _output.emit(strings.get(R.string.term_error_native_lib) + "\r\n")
            return@withContext
        }
        stop()
        val envArray = env.map { "${it.key}=${it.value}" }.toTypedArray()
        val pids = IntArray(1)
        val fd = createSubprocess(cmd, args, envArray, pids, cols, rows)
        ptyFd = fd
        pid = pids[0]

        if (fd > 0) {
            _isRunning.value = true
            readLoop(fd, pids[0])
        } else {
            _output.emit(strings.get(R.string.term_error_pty, fd) + "\r\n")
        }
    }

    private suspend fun readLoop(fd: Int, childPid: Int) = withContext(Dispatchers.IO) {
        val buffer = ByteArray(16384)
        // Streaming decoder: a multi-byte UTF-8 character split across two reads
        // is completed on the next read instead of turning into U+FFFD.
        val decoder = Charsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPLACE)
            .onUnmappableCharacter(CodingErrorAction.REPLACE)
        val bytes = ByteBuffer.allocate(buffer.size + 8)
        val chars = CharBuffer.allocate(buffer.size + 8)
        try {
            while (ptyFd == fd) {
                val n = readFromPty(fd, buffer)
                if (n > 0) {
                    bytes.put(buffer, 0, n)
                    bytes.flip()
                    decoder.decode(bytes, chars, false)
                    bytes.compact() // keeps an incomplete trailing sequence for the next read
                    chars.flip()
                    if (chars.hasRemaining()) _output.emit(chars.toString())
                    chars.clear()
                } else if (n <= 0) {
                    break // -1: the shell is gone (EIO); 0: end of stream (would spin)
                }
            }
        } finally {
            closePty(fd)
            reap(childPid)
            // A newer session may already own this terminal; only reset our own state.
            if (ptyFd == fd) {
                _isRunning.value = false
                ptyFd = -1
                pid = -1 // the process is gone; never signal a PID that may be reused
            }
        }
    }

    /** Collects the exit status so the process does not stay behind as a zombie. */
    private suspend fun reap(childPid: Int) {
        if (childPid <= 0) return
        repeat(30) {
            if (waitPid(childPid, true) != 0) return
            delay(100)
        }
        // Still alive 3 s after its terminal closed: end it and wait for it.
        terminateProcess(childPid)
        waitPid(childPid, false)
    }

    suspend fun write(text: String) = withContext(writer) { writeNow(text) }

    /** Queues [text] for the shell without waiting; keeps the order of the calls. */
    fun send(text: String) {
        writes.launch { writeNow(text) }
    }

    private fun writeNow(text: String) {
        val fd = ptyFd
        if (nativeLoaded && fd > 0) writeToPty(fd, text.toByteArray())
    }

    /**
     * True when the shell itself has the terminal (it is at its prompt), not a program it
     * runs: Run and the installs type their command only then, never into a program. A
     * shell without job control keeps everything in proot's group, which counts as the
     * shell (as before).
     */
    fun shellAtPrompt(): Boolean {
        val group = foregroundGroup()
        if (group <= 0) return false
        val name = try { ProcScan.programName(File("/proc/$group/cmdline").readBytes()) } catch (_: Exception) { null }
            ?.removePrefix("-") ?: return false
        return name in SHELLS || name.startsWith("libproot")
    }

    private companion object {
        val SHELLS = setOf("bash", "sh", "dash", "zsh", "ksh", "fish", "mksh")
    }

    fun resize(cols: Int, rows: Int) {
        if (cols <= 0 || rows <= 0) return
        this.cols = cols
        this.rows = rows
        if (nativeLoaded && ptyFd > 0) {
            resizePty(ptyFd, cols, rows)
        }
    }

    fun stop() {
        if (nativeLoaded && pid > 0) {
            terminateProcess(pid)
            pid = -1
        }
        ptyFd = -1
        _isRunning.value = false
    }

    /** Process group of the job in the foreground of this terminal, or -1 (no shell). */
    fun foregroundGroup(): Int {
        val fd = ptyFd
        return if (nativeLoaded && fd > 0) foregroundGroup(fd) else -1
    }

    private external fun foregroundGroup(fd: Int): Int
    private external fun createSubprocess(cmd: String, args: Array<String>, envp: Array<String>, processId: IntArray, cols: Int, rows: Int): Int
    private external fun readFromPty(fd: Int, buffer: ByteArray): Int
    private external fun writeToPty(fd: Int, buffer: ByteArray): Int
    private external fun resizePty(fd: Int, cols: Int, rows: Int)
    private external fun terminateProcess(pid: Int)
    private external fun closePty(fd: Int)
    private external fun waitPid(pid: Int, noHang: Boolean): Int
}
