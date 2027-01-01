package com.slayereditor.app.ui.editor

import com.slayereditor.app.ui.CustomLanguage

/**
 * Languages the app can detect in the Debian environment and add automatically.
 * Each one runs a single source file with one command (so it fits the custom-language
 * model): interpreters run `tool file`, and compiled ones (compiled = true) do
 * `tool -o /tmp/slayer_out flags file && /tmp/slayer_out`. [probe] is the binary
 * looked up on PATH to decide whether the language is installed.
 *
 * The four built-in languages (C, C++, JavaScript, Python) are intentionally absent;
 * they already appear in New File and Settings.
 */
object LanguageCatalog {
    data class Known(
        val name: String,
        val tool: String,
        val extension: String,
        val flags: String,
        val compiled: Boolean,
        val probe: String,
    )

    val all = listOf(
        Known("Rust", "rustc", "rs", "--edition 2024", true, "rustc"),
        // LLVM IR: clang compiles a .ll straight to a binary (no separate llvm meta needed).
        Known("LLVM IR", "clang", "ll", "", true, "clang"),
        Known("Go", "go build", "go", "", true, "go"),
        Known("Ruby", "ruby", "rb", "", false, "ruby"),
        Known("Perl", "perl", "pl", "", false, "perl"),
        Known("Lua", "lua", "lua", "", false, "lua"),
        Known("PHP", "php", "php", "", false, "php"),
        Known("R", "Rscript", "r", "", false, "Rscript"),
        Known("Julia", "julia", "jl", "", false, "julia"),
        Known("Haskell", "runghc", "hs", "", false, "runghc"),
        Known("Swift", "swift", "swift", "", false, "swift"),
        Known("Dart", "dart", "dart", "", false, "dart"),
        Known("Java", "java", "java", "", false, "javac"),
        // Two Kotlin entries so New File offers both: a program (.kt, compiled and run)
        // and a script (.kts, run with `kotlinc -script`). The Run dispatches by extension.
        Known("Kotlin", "kotlin", "kt", "", false, "kotlin"),
        Known("Kotlin Script", "kotlin", "kts", "", false, "kotlin"),
        Known("Tcl", "tclsh", "tcl", "", false, "tclsh"),
        Known("Groovy", "groovy", "groovy", "", false, "groovy"),
    )

    /**
     * The installed languages (per [isInstalled]) not already covered: skips names
     * and extensions already taken by a custom language or reserved by a built-in.
     */
    fun detect(
        isInstalled: (String) -> Boolean,
        existingNames: Set<String>,
        existingExtensions: Set<String>,
        reservedExtensions: Set<String>,
    ): List<CustomLanguage> {
        val names = existingNames.map { it.lowercase() }.toSet()
        val exts = (existingExtensions + reservedExtensions).map { it.lowercase() }.toSet()
        return all.filter { k ->
            isInstalled(k.probe) &&
                k.name.lowercase() !in names &&
                k.extension.lowercase() !in exts
        }.map { CustomLanguage(it.name, it.tool, it.extension, it.flags, it.compiled) }
    }

    /**
     * Whether [language] is one of this catalog and its tool is gone: the settings outlive
     * the packages (apt remove, Debian reinstalled, Android's backup restored into a new
     * install). One with a name or a tool of the user's own is never missing: only they
     * know where that tool is.
     */
    fun isMissing(language: CustomLanguage, isInstalled: (String) -> Boolean): Boolean {
        val known = all.find { it.name.equals(language.name, ignoreCase = true) && it.tool == language.runTool }
        return known != null && !isInstalled(known.probe)
    }
}
