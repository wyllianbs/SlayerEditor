package com.slayereditor.app.engine.lsp

import com.slayereditor.app.data.Language

/**
 * A language server the app knows how to install. Commands run inside Debian (proot).
 * Debian Trixie packages clangd and python3-pylsp; pyright and
 * typescript-language-server come from npm, and ruff from pipx (plain pip is
 * blocked by PEP 668).
 */
/** apt-get that waits up to 5 minutes for a lock held by another apt (a terminal, the package picker). */
private const val APT = "apt-get -o DPkg::Lock::Timeout=300"

/**
 * The rust-analyzer release installed when Debian has no package for it, and the SHA-256
 * of its two builds as GitHub lists them (`gh api repos/rust-lang/rust-analyzer/releases/tags/<tag>`,
 * field `digest`). Updating it means updating all three together.
 */
internal const val RUST_ANALYZER_RELEASE = "2026-11-23"
internal const val RUST_ANALYZER_SHA256_X86_64 = "99748126069cc1360e2729e45ae7b563a2b885def41c0d600de8e5977a7adf13"
internal const val RUST_ANALYZER_SHA256_AARCH64 = "cf7e9c2cd34540da92473d47f0866c9515425da01116e7aaca988c9b19408285"

enum class LspPreset(
    val id: String,
    val label: String,
    val command: String,
    val binary: String,
    val installCommand: String,
    /** What the install pulls in, shown before the user confirms. */
    val installs: String,
    /**
     * Undoes [installCommand]. nodejs/npm and pipx stay: they are shared by other
     * servers and may be used on their own.
     */
    val uninstallCommand: String,
    /** Extra files that must exist besides [binary] (e.g. plugins the server needs). */
    val requiredPaths: List<String> = emptyList(),
    /** The section name the server uses in workspace/configuration requests. */
    val settingsSection: String = binary,
) {
    CLANGD(
        "clangd", "clangd",
        "clangd --header-insertion=never", "clangd",
        "$APT update && $APT install -y clangd",
        "apt: clangd",
        "$APT remove -y clangd && $APT autoremove -y",
    ),
    PYLSP_PYRIGHT(
        "pylsp+pyright", "pylsp + Pyright",
        "", "",
        "",
        "apt: python3-pylsp python3-pyflakes python3-pycodestyle · npm: pyright",
        "",
        settingsSection = "",
    ),
    PYRIGHT(
        "pyright", "Pyright",
        "pyright-langserver --stdio", "pyright-langserver",
        "$APT update && $APT install -y nodejs npm && npm install -g pyright@1",
        "apt: nodejs npm · npm: pyright",
        "npm uninstall -g pyright",
        settingsSection = "python",
    ),
    // pylsp only reports problems through plugins, which Debian lists as mere
    // Suggests (not installed by apt): pyflakes (errors) and pycodestyle (PEP 8).
    PYLSP(
        "pylsp", "pylsp",
        "pylsp", "pylsp",
        "$APT update && $APT install -y python3-pylsp python3-pyflakes python3-pycodestyle",
        "apt: python3-pylsp python3-pyflakes python3-pycodestyle",
        "$APT remove -y python3-pylsp python3-pyflakes python3-pycodestyle && $APT autoremove -y",
        requiredPaths = listOf("/usr/lib/python3/dist-packages/pyflakes"),
    ),
    RUFF(
        "ruff", "Ruff",
        "ruff server", "ruff",
        "$APT update && $APT install -y pipx && PIPX_HOME=/opt/pipx PIPX_BIN_DIR=/usr/local/bin pipx install ruff",
        "apt: pipx · pipx: ruff",
        "PIPX_HOME=/opt/pipx PIPX_BIN_DIR=/usr/local/bin pipx uninstall ruff",
    ),
    TYPESCRIPT(
        "typescript-language-server", "TypeScript Language Server",
        "typescript-language-server --stdio", "typescript-language-server",
        "$APT update && $APT install -y nodejs npm && npm install -g typescript-language-server@4 typescript@5",
        "apt: nodejs npm · npm: typescript-language-server typescript",
        "npm uninstall -g typescript-language-server typescript",
    ),
    GOPLS(
        "gopls", "gopls",
        "gopls", "gopls",
        "command -v go >/dev/null || $APT install -y golang-go || exit 1; " +
            "export GOTOOLCHAIN=local CGO_ENABLED=0 GOBIN=/usr/local/bin; " +
            "if go install golang.org/x/tools/gopls@latest 2>/dev/null; then exit 0; fi; " +
            "echo 'Latest gopls incompatible, finding best version...'; " +
            "GO_V=\$(go env GOVERSION | sed 's/go//'); " +
            "GO_N=\$(echo \$GO_V | awk -F. '{printf \"%d%04d%04d\",\$1,\$2,(\$3+0)}'); " +
            "fetch(){ curl -sS \"\$1\" 2>/dev/null || wget -qO- \"\$1\" 2>/dev/null; }; " +
            "for V in \$(fetch https://proxy.golang.org/golang.org/x/tools/gopls/@v/list " +
            "| grep -E '^v[0-9]+\\.[0-9]+\\.[0-9]+\$' | sort -rV | head -20); do " +
            "R=\$(fetch \"https://proxy.golang.org/golang.org/x/tools/gopls/@v/\${V}.mod\" " +
            "| awk '/^go /{print \$2}'); [ -z \"\$R\" ] && continue; " +
            "RN=\$(echo \$R | awk -F. '{printf \"%d%04d%04d\",\$1,\$2,(\$3+0)}'); " +
            "if [ \"\$GO_N\" -ge \"\$RN\" ]; then " +
            "echo \"Installing gopls \$V (requires go \$R, have \$GO_V)\"; " +
            "go install \"golang.org/x/tools/gopls@\$V\" && exit 0; fi; done; " +
            "echo 'Proxy unreachable, trying known versions...'; " +
            "for V in v0.20.0 v0.18.1 v0.16.2; do " +
            "go install \"golang.org/x/tools/gopls@\$V\" 2>/dev/null && exit 0; done; " +
            "echo \"No compatible gopls for go \$GO_V\" >&2; exit 1",
        "go install: gopls (auto-detect version)",
        "rm -f /usr/local/bin/gopls",
    ),
    RUST_ANALYZER(
        "rust-analyzer", "rust-analyzer",
        "rust-analyzer", "rust-analyzer",
        // Without a Debian package: a pinned release, installed only when its SHA-256 matches
        // the one recorded here (a changed or truncated download is refused). It goes to a
        // temporary file first, so a failed download never leaves an empty "rust-analyzer"
        // that looks installed.
        "$APT update && $APT install -y rust-analyzer 2>/dev/null || " +
            "($APT install -y curl ca-certificates >/dev/null && T=\$(mktemp) && " +
            "case \$(uname -m) in x86_64) S=$RUST_ANALYZER_SHA256_X86_64 ;; aarch64) S=$RUST_ANALYZER_SHA256_AARCH64 ;; *) exit 1 ;; esac && " +
            "curl -fsSL -o \"\$T\" https://github.com/rust-lang/rust-analyzer/releases/download/$RUST_ANALYZER_RELEASE/rust-analyzer-\$(uname -m)-unknown-linux-gnu.gz " +
            "&& echo \"\$S  \$T\" | sha256sum -c --quiet " +
            "&& gunzip -c \"\$T\" > /usr/local/bin/rust-analyzer.new && chmod +x /usr/local/bin/rust-analyzer.new " +
            "&& mv /usr/local/bin/rust-analyzer.new /usr/local/bin/rust-analyzer; R=\$?; rm -f \"\$T\" /usr/local/bin/rust-analyzer.new; exit \$R)",
        "rust-analyzer",
        "rm -f /usr/local/bin/rust-analyzer",
    );

    companion object {
        const val CUSTOM = "custom"

        fun byId(id: String): LspPreset? = entries.find { it.id == id }

        /** Presets offered for a built-in language; the first is the default. */
        fun forLanguage(language: Language): List<LspPreset> = when (language) {
            Language.C, Language.CPP -> listOf(CLANGD)
            Language.PYTHON -> listOf(PYLSP_PYRIGHT, PYRIGHT, PYLSP, RUFF)
            Language.JAVASCRIPT -> listOf(TYPESCRIPT)
            Language.GO -> listOf(GOPLS)
            Language.RUST -> listOf(RUST_ANALYZER)
            Language.TEXT -> emptyList()
        }
    }
}

/**
 * The user's LSP choice for one language. [preset] is a [LspPreset.id] or
 * [LspPreset.CUSTOM]; [command]/[installCommand] are only used for custom servers.
 */
data class LspConfig(
    val enabled: Boolean = false,
    val preset: String = "",
    val command: String = "",
    val installCommand: String = "",
    val uninstallCommand: String = "",
    val initializationOptions: String = "",
)

/** A fully resolved server to start for one language key. */
data class LspServerSpec(
    val key: String,
    val command: String,
    val binary: String,
    val installCommand: String,
    val uninstallCommand: String = "",
    /** Extra files that must exist for the server to be usable. */
    val requiredPaths: List<String> = emptyList(),
    /** Compiler flags clangd should assume when there is no compile database. */
    val fallbackFlags: List<String> = emptyList(),
    /** Raw JSON string for initializationOptions in the LSP initialize request. */
    val initializationOptions: String = "",
    /** The section name the server uses in workspace/configuration requests. */
    val settingsSection: String = binary,
)

enum class LspInstallState { UNKNOWN, NOT_INSTALLED, INSTALLING, INSTALLED, FAILED, REMOVING }

data class LspDiagnostic(
    val startLine: Int,
    val startChar: Int,
    val endLine: Int,
    val endChar: Int,
    /** 1 error, 2 warning, 3 information, 4 hint (LSP DiagnosticSeverity). */
    val severity: Int,
    val message: String,
    val source: String?,
)

data class LspCompletion(
    val label: String,
    val insertText: String,
    val detail: String?,
    /** Start offset of the text the item replaces (null: the word before the cursor). */
    val replaceStart: Int?,
)

/** LSP positions count UTF-16 code units, like Kotlin string indices. */
object LspText {
    /**
     * Line starts of the last text seen. Diagnostics and completions map dozens to
     * thousands of positions in the same text in a row: the index makes each one a
     * binary search instead of a scan from the top of the file.
     */
    private class Lines(val text: String, val starts: IntArray)

    @Volatile private var lines: Lines? = null

    private fun lineStarts(text: String): IntArray {
        lines?.takeIf { it.text === text }?.let { return it.starts }
        val out = ArrayList<Int>()
        out.add(0)
        for (i in text.indices) if (text[i] == '\n') out.add(i + 1)
        return out.toIntArray().also { lines = Lines(text, it) }
    }

    fun offsetToPosition(text: String, offset: Int): Pair<Int, Int> {
        val end = offset.coerceIn(0, text.length)
        val starts = lineStarts(text)
        val idx = starts.binarySearch(end)
        val line = if (idx >= 0) idx else -idx - 2
        return line to (end - starts[line])
    }

    fun positionToOffset(text: String, line: Int, character: Int): Int {
        val starts = lineStarts(text)
        if (line < 0) return 0
        if (line >= starts.size) return text.length
        val start = starts[line]
        val lineEnd = if (line + 1 < starts.size) starts[line + 1] - 1 else text.length
        return (start + character).coerceIn(start, lineEnd)
    }

    fun uriForPath(path: String): String =
        "file://" + path.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }

    /** Servers may re-encode URIs; compare them decoded. */
    fun normalizeUri(uri: String): String = java.net.URLDecoder.decode(uri.replace("+", "%2B"), "UTF-8")
}
