package com.slayereditor.app.ui.editor

/**
 * Starter "Hello, World!" templates for many languages, installed or not. A custom
 * language is identified by its extension, then its tool, then its name, so adding
 * e.g. Rust (name "Rust", tool "rustc", ext "rs") gets the Rust template instead of
 * a generic shell one. Unknown tools fall back to a shell/echo script.
 */
object CodeTemplates {
    private data class Entry(
        val names: Set<String>,
        val tools: Set<String>,
        val exts: Set<String>,
        val template: String,
    )

    private val entries = listOf(
        Entry(setOf("c"), setOf("gcc", "clang", "cc", "tcc"), setOf("c", "h"),
            "#include <stdio.h>\n\nint main(void) {\n    printf(\"Hello, World!\\n\");\n    return 0;\n}\n"),
        Entry(setOf("c++", "cpp", "cplusplus"), setOf("g++", "clang++", "c++"), setOf("cpp", "cc", "cxx", "c++", "hpp", "hxx", "h++"),
            "#include <iostream>\n\nint main() {\n    std::cout << \"Hello, World!\" << std::endl;\n    return 0;\n}\n"),
        Entry(setOf("rust"), setOf("rustc", "cargo"), setOf("rs"),
            "fn main() {\n    println!(\"Hello, World!\");\n}\n"),
        // LLVM IR: compiled with `clang main.ll -o out`. Opaque pointers (ptr) need
        // clang/LLVM 15+, which Debian trixie has; puts() links against libc.
        Entry(setOf("llvm ir", "llvmir", "llvm", "ll"), setOf("clang", "llc", "lli", "llvm-as"), setOf("ll"),
            "@.str = private constant [15 x i8] c\"Hello, World!\\0A\\00\"\n\n" +
                "declare i32 @puts(ptr)\n\n" +
                "define i32 @main() {\n  %r = call i32 @puts(ptr @.str)\n  ret i32 0\n}\n"),
        Entry(setOf("go", "golang"), setOf("go"), setOf("go"),
            "package main\n\nimport \"fmt\"\n\nfunc main() {\n    fmt.Println(\"Hello, World!\")\n}\n"),
        Entry(setOf("python"), setOf("python", "python3", "pypy"), setOf("py", "pyw", "pyi"),
            "print(\"Hello, World!\")\n"),
        Entry(setOf("javascript", "js", "node", "nodejs"), setOf("node", "nodejs", "gjs", "deno", "bun"), setOf("js", "mjs", "cjs"),
            "console.log(\"Hello, World!\");\n"),
        Entry(setOf("typescript", "ts"), setOf("tsc", "ts-node", "deno"), setOf("ts", "tsx"),
            "const message: string = \"Hello, World!\";\nconsole.log(message);\n"),
        Entry(setOf("ruby"), setOf("ruby", "irb"), setOf("rb"),
            "puts \"Hello, World!\"\n"),
        Entry(setOf("perl"), setOf("perl"), setOf("pl", "pm"),
            "print \"Hello, World!\\n\";\n"),
        Entry(setOf("lua"), setOf("lua", "luajit"), setOf("lua"),
            "print(\"Hello, World!\")\n"),
        Entry(setOf("php"), setOf("php"), setOf("php"),
            "<?php\necho \"Hello, World!\\n\";\n"),
        Entry(setOf("r"), setOf("rscript", "r"), setOf("r"),
            "cat(\"Hello, World!\\n\")\n"),
        Entry(setOf("java"), setOf("java", "javac"), setOf("java"),
            // Non-public class so `javac <file>.java` works whatever the file is named,
            // and `java Main` runs it (RunSources compiles Java with javac + java Main).
            "class Main {\n    public static void main(String[] args) {\n        System.out.println(\"Hello, World!\");\n    }\n}\n"),
        // Kotlin script (.kts): top-level code runs directly (no fun main). Must come
        // before the program entry so a .kts picks this one.
        Entry(setOf("kotlin script", "kotlinscript"), setOf("kotlin", "kotlinc"), setOf("kts"),
            "println(\"Hello, World!\")\n"),
        Entry(setOf("kotlin"), setOf("kotlin", "kotlinc"), setOf("kt"),
            "fun main() {\n    println(\"Hello, World!\")\n}\n"),
        Entry(setOf("swift"), setOf("swift", "swiftc"), setOf("swift"),
            "print(\"Hello, World!\")\n"),
        Entry(setOf("haskell"), setOf("ghc", "runghc", "runhaskell", "stack"), setOf("hs", "lhs"),
            "main :: IO ()\nmain = putStrLn \"Hello, World!\"\n"),
        Entry(setOf("c#", "csharp", "cs"), setOf("csc", "mcs", "dotnet"), setOf("cs"),
            "using System;\n\nclass Program {\n    static void Main() {\n        Console.WriteLine(\"Hello, World!\");\n    }\n}\n"),
        Entry(setOf("f#", "fsharp"), setOf("fsharpc", "dotnet"), setOf("fs", "fsx"),
            "printfn \"Hello, World!\"\n"),
        Entry(setOf("dart"), setOf("dart"), setOf("dart"),
            "void main() {\n  print('Hello, World!');\n}\n"),
        Entry(setOf("scala"), setOf("scala", "scalac"), setOf("scala", "sc"),
            "object Main extends App {\n  println(\"Hello, World!\")\n}\n"),
        Entry(setOf("julia"), setOf("julia"), setOf("jl"),
            "println(\"Hello, World!\")\n"),
        Entry(setOf("nim"), setOf("nim"), setOf("nim"),
            "echo \"Hello, World!\"\n"),
        Entry(setOf("zig"), setOf("zig"), setOf("zig"),
            "const std = @import(\"std\");\n\npub fn main() void {\n    std.debug.print(\"Hello, World!\\n\", .{});\n}\n"),
        Entry(setOf("fortran"), setOf("gfortran", "f95"), setOf("f90", "f95", "f03", "for", "f"),
            "program hello\n    print *, \"Hello, World!\"\nend program hello\n"),
        Entry(setOf("pascal"), setOf("fpc", "freepascal"), setOf("pas", "pp"),
            "program Hello;\nbegin\n  writeln('Hello, World!');\nend.\n"),
        Entry(setOf("groovy"), setOf("groovy"), setOf("groovy", "gvy"),
            "println 'Hello, World!'\n"),
        Entry(setOf("clojure"), setOf("clojure", "clj"), setOf("clj", "cljs"),
            "(println \"Hello, World!\")\n"),
        Entry(setOf("elixir"), setOf("elixir", "iex"), setOf("ex", "exs"),
            "IO.puts(\"Hello, World!\")\n"),
        Entry(setOf("erlang"), setOf("erl", "escript"), setOf("erl"),
            "-module(main).\n-export([main/0]).\n\nmain() -> io:format(\"Hello, World!~n\").\n"),
        Entry(setOf("crystal"), setOf("crystal"), setOf("cr"),
            "puts \"Hello, World!\"\n"),
        Entry(setOf("ocaml"), setOf("ocaml", "ocamlfind"), setOf("ml"),
            "print_string \"Hello, World!\\n\"\n"),
        Entry(setOf("tcl"), setOf("tclsh", "wish"), setOf("tcl"),
            "puts \"Hello, World!\"\n"),
    )

    /** Picks the best template for a language identified by [name], [tool] and [extension]. */
    fun templateFor(name: String, tool: String, extension: String): String {
        val ext = extension.lowercase().trim().removePrefix(".")
        val nmRaw = name.lowercase().trim()
        val nmN = norm(name)
        val tlRaw = tool.lowercase().trim()
        val tlN = norm(tool)
        entries.firstOrNull { ext.isNotEmpty() && ext in it.exts }?.let { return it.template }
        entries.firstOrNull { tlRaw.isNotEmpty() && (tlRaw in it.tools || tlN in it.tools) }?.let { return it.template }
        entries.firstOrNull { nmRaw.isNotEmpty() && (nmRaw in it.names || nmN in it.names || nmRaw in it.tools) }?.let { return it.template }
        return shellFallback(tool.ifBlank { name })
    }

    /** Lowercases and drops a trailing version suffix, so "python3" matches "python". */
    private fun norm(s: String): String = s.lowercase().trim().trimEnd { it.isDigit() || it == '.' }

    private fun shellFallback(interpreter: String): String {
        val raw = interpreter.trim()
        return when (norm(raw)) {
            "bash", "sh", "zsh", "ksh", "dash", "fish", "csh", "tcsh" -> "#!/bin/$raw\necho \"Hello, World!\"\n"
            "awk", "gawk" -> "BEGIN { print \"Hello, World!\" }\n"
            "sed" -> "# sed script\n"
            "make", "gmake" -> "all:\n\t@echo \"Hello, World!\"\n"
            "powershell", "pwsh" -> "Write-Host \"Hello, World!\"\n"
            else -> "echo \"Hello, World!\"\n"
        }
    }
}
