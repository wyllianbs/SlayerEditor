package com.slayereditor.app.ui.editor

/**
 * Chooses which source files a Run uses and builds the shell command, for the
 * languages whose compiler takes several files on the command line (C, C++, Go,
 * Java). Other languages run a single entry file and resolve the rest themselves
 * (Rust via `mod`, Python/JS via imports), so they do not go through here.
 */
object RunSources {
    /** Extensions whose Run compiles every file in the folder (or the chosen group). */
    val MULTI_FILE_EXTS = setOf("c", "cpp", "cc", "cxx", "c++", "go", "java")

    fun isMultiFile(ext: String): Boolean = ext.lowercase() in MULTI_FILE_EXTS

    /** Where Run puts the compiled program; the first terminal tab keeps the classic name. */
    const val DEFAULT_OUT = "/tmp/slayer_out"

    /** The binary for a run in terminal tab [tabSuffix] (null for the first tab). */
    fun outputPath(tabSuffix: Int?): String = if (tabSuffix == null) DEFAULT_OUT else "${DEFAULT_OUT}_$tabSuffix"

    /** C/C++ headers: never passed to the compiler, only #included by the sources. */
    val HEADER_EXTS = setOf("h", "hpp", "hh", "hxx", "h++")

    fun extOf(name: String): String = name.substringAfterLast('/').substringAfterLast('.', "").lowercase()

    fun isHeader(name: String): Boolean = extOf(name) in HEADER_EXTS

    /**
     * The source extension a Run from header [headerExt] compiles: a C++-only header
     * means C++; a plain `.h` follows the [sources] around it (C++ only when they are
     * all C++), defaulting to C.
     */
    fun sourceExtForHeader(headerExt: String, sources: List<String>): String {
        if (headerExt.lowercase() != "h") return "cpp"
        val exts = sources.map(::extOf).filter { it in MULTI_FILE_EXTS }
        return if (exts.isNotEmpty() && exts.none { it == "c" }) exts.first() else "c"
    }

    /**
     * The files to compile: the [group]'s files (full paths, across folders) when the
     * active file belongs to one; otherwise [dirNames] (names in the active file's
     * folder, already filtered to the right extension by the caller). De-duplicated.
     */
    fun resolveNames(dirNames: List<String>, group: List<String>?): List<String> =
        (group ?: dirNames).distinct()

    /**
     * Keeps at most one entry point so two standalone programs — each with its own
     * `main` — sitting in the same folder are not linked together (which fails with
     * "multiple definition of `main`"). With 0 or 1 entry files the list is left as
     * is, so a library plus its `main` still compile together. With 2 or more, only
     * [active] and the non-entry files are kept, dropping the other programs' entry
     * files. For an explicit build group the caller skips this (the user chose the
     * files); linking-free languages like Java skip it too.
     */
    fun withSingleEntry(names: List<String>, active: String, isEntry: (String) -> Boolean): List<String> {
        val entries = names.filter(isEntry)
        if (entries.size <= 1) return names
        return names.filter { it == active || !isEntry(it) }
    }

    /**
     * The shell command to compile/run [files] (already shell-quoted) of [ext], in
     * [dirQuoted]. C/C++ link to a binary and run it; Go uses `go run`; Java compiles
     * with javac and runs the Main class.
     */
    fun command(ext: String, tool: String, flags: String, dirQuoted: String, files: List<String>, out: String = DEFAULT_OUT): String {
        val srcs = files.joinToString(" ")
        val f = if (flags.isBlank()) "" else "$flags "
        return when (ext.lowercase()) {
            "go" -> "cd $dirQuoted && go run $srcs"
            "java" -> "cd $dirQuoted && javac $srcs && java Main"
            else -> "cd $dirQuoted && $tool $f$srcs -o $out && $out"
        }
    }
}
