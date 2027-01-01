package com.slayereditor.app.testing

import java.io.File

/**
 * The project's own files, for the policy tests that read the code, the manifest or the
 * resources. Unit tests run from the app module directory.
 */
object Sources {
    val module: File = File(".").canonicalFile
    val project: File = checkNotNull(module.parentFile) { "the app module has no parent folder" }
    val main = File(module, "src/main")
    val assets = File(main, "assets")
    /** Maintenance scripts (PRoot build, emulator tests), kept out of the repository. */
    val tools = File(project, "tools")
    private val kotlinRoot = File(main, "java")

    fun file(path: String): File = File(module, path).also { require(it.isFile) { "missing $path" } }

    fun text(path: String): String = file(path).readText()

    /** A main Kotlin source by its path below com/slayereditor/app, e.g. "ui/EditorViewModel.kt". */
    fun kt(path: String): String = File(kotlinRoot, "com/slayereditor/app/$path").readText()

    /** Every main Kotlin source as (path relative to the module, text without comments). */
    val kotlin: List<Pair<String, String>> by lazy {
        kotlinRoot.walkTopDown().filter { it.isFile && it.extension == "kt" }
            .map { it.relativeTo(module).path to stripComments(it.readText()) }
            .sortedBy { it.first }.toList()
    }

    data class Hit(val path: String, val line: Int, val text: String) {
        val file: String get() = path.substringAfterLast('/')
        override fun toString() = "$path:$line: ${text.trim()}"
    }

    /** Code lines (comments removed) that match [regex], in the files [inFile] accepts. */
    fun grep(regex: Regex, inFile: (String) -> Boolean = { true }): List<Hit> =
        kotlin.filter { inFile(it.first) }.flatMap { (path, text) ->
            text.lines().mapIndexedNotNull { i, line -> if (regex.containsMatchIn(line)) Hit(path, i + 1, line) else null }
        }

    /**
     * [text] (Kotlin) without its comments. Line breaks stay, so line numbers still match;
     * string and char literals are kept as they are ("http://..." is not a comment).
     */
    fun stripComments(text: String): String {
        val out = StringBuilder(text.length)
        var i = 0
        var blockDepth = 0 // Kotlin block comments nest
        val n = text.length
        while (i < n) {
            val c = text[i]
            val next = if (i + 1 < n) text[i + 1] else '\u0000'
            when {
                blockDepth > 0 -> {
                    when {
                        c == '/' && next == '*' -> { blockDepth++; i += 2 }
                        c == '*' && next == '/' -> { blockDepth--; i += 2 }
                        else -> { if (c == '\n') out.append('\n'); i++ }
                    }
                }
                c == '/' && next == '*' -> { blockDepth = 1; i += 2 }
                c == '/' && next == '/' -> { while (i < n && text[i] != '\n') i++ }
                text.startsWith("\"\"\"", i) -> {
                    val end = text.indexOf("\"\"\"", i + 3).let { if (it < 0) n else it + 3 }
                    out.append(text, i, end); i = end
                }
                c == '"' || c == '\'' -> {
                    var j = i + 1
                    while (j < n && text[j] != c && text[j] != '\n') { if (text[j] == '\\') j++; j++ }
                    val end = minOf(j + 1, n)
                    out.append(text, i, end); i = end
                }
                else -> { out.append(c); i++ }
            }
        }
        return out.toString()
    }
}
