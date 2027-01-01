package com.slayereditor.app.testing

import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Runs the app's shell scripts and tools on the build machine (tests skip without them). */
object Shell {
    data class Result(val exit: Int, val out: String)

    val bash: String? = listOf("/bin/bash", "/usr/bin/bash").firstOrNull { File(it).canExecute() }

    /** [tool] on the PATH, or null. */
    fun which(tool: String): String? =
        System.getenv("PATH").orEmpty().split(File.pathSeparator)
            .map { File(it, tool) }.firstOrNull { it.isFile && it.canExecute() }?.path

    val isRoot: Boolean by lazy { run(listOf("id", "-u")).out.trim() == "0" }

    fun run(
        cmd: List<String>,
        env: Map<String, String> = emptyMap(),
        dir: File? = null,
        stdin: String? = null,
        timeoutSeconds: Long = 60,
    ): Result {
        val pb = ProcessBuilder(cmd).redirectErrorStream(true)
        dir?.let { pb.directory(it) }
        pb.environment().putAll(env)
        val p = pb.start()
        p.outputStream.use { if (stdin != null) it.write(stdin.toByteArray()) }
        val out = StringBuilder()
        val reader = thread(isDaemon = true) { out.append(p.inputStream.bufferedReader().readText()) }
        if (!p.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
            p.destroyForcibly()
            reader.join(1000)
            throw AssertionError("timed out: $cmd\n$out")
        }
        reader.join()
        return Result(p.exitValue(), out.toString())
    }

    fun bash(script: String, env: Map<String, String> = emptyMap(), dir: File? = null, interactive: Boolean = false): Result =
        run(listOfNotNull(bash ?: error("no bash"), if (interactive) "-i" else null, "-c", script), env, dir)
}
