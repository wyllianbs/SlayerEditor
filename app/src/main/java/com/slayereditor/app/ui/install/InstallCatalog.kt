package com.slayereditor.app.ui.install

/**
 * The selectable languages/toolchains in the package manager popup and their apt
 * packages (fine-grained: each item installs exactly what it needs). Native
 * compilers depend on the C toolchain (gcc + libc6-dev, for the linker and the
 * crt objects), expressed here as [requires] so the popup can enforce it: picking
 * Clang or Rust forces "c" on and locks it with a notice.
 */
data class InstallOption(
    val id: String,
    /** apt packages to install; empty for Rust, whose package comes from the variant. */
    val packages: List<String>,
    /** A binary looked up on PATH to tell whether this item is already installed. */
    val probe: String,
    val defaultChecked: Boolean,
    /** Ids this one needs (transitively resolved), e.g. clang/rust need "c". */
    val requires: List<String> = emptyList(),
)

object InstallCatalog {
    const val RUST_MINIMAL = "rustc"   // just the compiler
    const val RUST_FULL = "rust-all"   // full toolchain: docs, clippy, rustfmt, gdb/lldb…
    const val JS_GJS = "gjs"           // GNOME JS: runs .js, no good REPL
    const val JS_NODE = "nodejs"       // Node.js: runs .js and enables the interactive console

    val options: List<InstallOption> = listOf(
        // Default (pre-checked)
        InstallOption("c",      listOf("gcc", "libc6-dev", "clang-format"), "gcc",     defaultChecked = true),
        InstallOption("cpp",    listOf("g++", "libc6-dev", "clang-format"), "g++",     defaultChecked = true),
        InstallOption("python", listOf("python3", "python3-autopep8"),      "python3", defaultChecked = true),
        // Alphabetical
        InstallOption("clang",  listOf("clang"),                 "clang",   defaultChecked = false, requires = listOf("c")),
        InstallOption("go",     listOf("golang"),                "go",      defaultChecked = false),
        InstallOption("js",     emptyList(),                     "gjs",     defaultChecked = false),
        InstallOption("kotlin", listOf("kotlin", "default-jdk"), "kotlin",  defaultChecked = false),
        InstallOption("llvm",   listOf("llvm"),                  "llc",     defaultChecked = false),
        InstallOption("r",      listOf("r-base"),                "Rscript", defaultChecked = false),
        InstallOption("rust",   emptyList(),                     "rustc",   defaultChecked = false, requires = listOf("c")),
    )

    private val byId = options.associateBy { it.id }
    fun option(id: String): InstallOption = byId.getValue(id)

    private val PACKAGE_LINE = Regex("(?:Unpacking|Setting up) ([^\\s:]+)")

    /** The last package apt says it is working on in [output] ("Unpacking gcc-14 ..."), or null. */
    fun packageIn(output: String): String? = PACKAGE_LINE.findAll(output).lastOrNull()?.groupValues?.get(1)

    /** [selected] plus every id required by it, transitively. */
    fun withRequired(selected: Set<String>): Set<String> {
        val out = selected.toMutableSet()
        var changed = true
        while (changed) {
            changed = false
            for (id in out.toList()) for (req in byId[id]?.requires.orEmpty()) if (out.add(req)) changed = true
        }
        return out
    }

    /** Selected items that force [id] on (they list it in [requires]); empty if none. */
    fun dependentsOf(id: String, selected: Set<String>): List<String> =
        selected.filter { it != id && id in byId[it]?.requires.orEmpty() }

    /** True when [id] must stay checked because a selected item depends on it. */
    fun isLockedBy(id: String, selected: Set<String>): Boolean = dependentsOf(id, selected).isNotEmpty()

    /**
     * The apt packages to install for [selected] (with required items pulled in and
     * de-duplicated), in catalog order. The Rust package follows [rustFull].
     */
    // The monospace fonts the editor and the terminal offer (a few MB). The big general
    // font sets (Noto, URW, Latin Modern...) took hundreds of MB on every first install;
    // they can still be installed with apt.
    private val baseFontPackages = listOf(
        "fontconfig",
        "fonts-cascadia-code",
        "fonts-dejavu-core",
        "fonts-firacode",
        "fonts-hack",
        "fonts-inconsolata",
        "fonts-jetbrains-mono",
        "fonts-noto-mono",
        "fonts-ubuntu",
    )

    fun packagesFor(selected: Set<String>, rustFull: Boolean, jsNode: Boolean): List<String> {
        val ids = withRequired(selected)
        val pkgs = LinkedHashSet<String>()
        pkgs.addAll(baseFontPackages)
        for (opt in options) if (opt.id in ids) {
            when (opt.id) {
                "rust" -> pkgs.add(if (rustFull) RUST_FULL else RUST_MINIMAL)
                "js" -> pkgs.add(if (jsNode) JS_NODE else JS_GJS)
                else -> pkgs.addAll(opt.packages)
            }
        }
        return pkgs.toList()
    }
}
