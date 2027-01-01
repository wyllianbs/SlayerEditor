package com.slayereditor.app.engine

import java.io.File

/**
 * Finds package managers running in the terminals, so an install the user typed
 * (`apt upgrade`, `apt install ...`) keeps going when the app leaves the screen.
 *
 * The app's own processes (proot and everything it runs) are listed in /proc. Under
 * proot every program is started through its loader, so the process name is the
 * loader's; the command line still holds the real argv, which is what is matched.
 */
object ProcScan {
    /** Programs whose run is a package install or upgrade. */
    val PACKAGE_TOOLS = setOf(
        "apt", "apt-get", "aptitude", "dpkg", "unattended-upgrade",
        "pip", "pip3", "pipx", "npm", "gem",
    )

    /** True when a process in one of [groups] (process group ids) is one of [names]. */
    fun groupsRun(groups: Set<Int>, names: Set<String> = PACKAGE_TOOLS, proc: File = File("/proc")): Boolean {
        if (groups.isEmpty()) return false
        val pids = proc.list() ?: return false
        for (name in pids) {
            if (name.isEmpty() || !name.all { it.isDigit() }) continue
            val dir = File(proc, name)
            val pgrp = try { statGroup(File(dir, "stat").readText()) } catch (_: Exception) { null } ?: continue
            if (pgrp !in groups) continue
            val tool = try { programName(File(dir, "cmdline").readBytes()) } catch (_: Exception) { null } ?: continue
            if (tool in names) return true
        }
        return false
    }

    /** The process group in a /proc/<pid>/stat line (the name may hold spaces or ')'). */
    fun statGroup(stat: String): Int? {
        val close = stat.lastIndexOf(')')
        if (close < 0) return null
        // After the name: state ppid pgrp ...
        val fields = stat.substring(close + 1).trim().split(' ')
        return fields.getOrNull(2)?.toIntOrNull()
    }

    /**
     * The program a /proc/<pid>/cmdline names: argv[0]'s file name, or, for an
     * interpreter running a script ("python3 -m pip", "node /usr/bin/npm"), the tool.
     */
    fun programName(cmdline: ByteArray): String? {
        val args = String(cmdline, Charsets.UTF_8).split('\u0000').filter { it.isNotEmpty() }
        val first = args.firstOrNull()?.substringAfterLast('/') ?: return null
        if (first.startsWith("python") || first == "node" || first == "nodejs") {
            if (args.getOrNull(1) == "-m") return args.getOrNull(2)
            args.getOrNull(1)?.substringAfterLast('/')?.let { return it }
        }
        return first
    }
}
