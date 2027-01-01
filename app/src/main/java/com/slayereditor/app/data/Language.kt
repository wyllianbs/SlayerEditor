package com.slayereditor.app.data

enum class Language(
    val displayName: String,
    val extension: String,
    val keywords: Set<String>,
    val types: Set<String>,
    val singleLineComment: String,
    val multiLineCommentStart: String,
    val multiLineCommentEnd: String,
) {
    C(
        displayName = "C",
        extension = "c",
        keywords = setOf(
            "auto", "break", "case", "const", "continue", "default", "do", "else",
            "enum", "extern", "for", "goto", "if", "inline", "register", "restrict",
            "return", "sizeof", "static", "struct", "switch", "typedef", "union",
            "volatile", "while", "_Alignas", "_Alignof", "_Atomic", "_Bool",
            "_Complex", "_Generic", "_Imaginary", "_Noreturn", "_Static_assert",
            "_Thread_local", "true", "false", "NULL",
        ),
        types = setOf(
            "char", "double", "float", "int", "long", "short", "signed", "unsigned",
            "void", "size_t", "int8_t", "int16_t", "int32_t", "int64_t",
            "uint8_t", "uint16_t", "uint32_t", "uint64_t",
        ),
        singleLineComment = "//",
        multiLineCommentStart = "/*",
        multiLineCommentEnd = "*/",
    ),

    CPP(
        displayName = "C++",
        extension = "cpp",
        keywords = setOf(
            "alignas", "alignof", "and", "and_eq", "asm", "atomic_cancel", "atomic_commit",
            "atomic_no_except", "auto", "bitand", "bitor", "break", "case", "catch",
            "class", "compl", "concept", "const", "const_cast", "consteval", "constexpr",
            "constinit", "continue", "co_await", "co_return", "co_yield", "decltype",
            "default", "delete", "do", "dynamic_cast", "else", "enum", "explicit",
            "export", "extern", "false", "for", "friend", "goto", "if", "inline",
            "mutable", "namespace", "new", "noexcept", "not", "not_eq", "nullptr",
            "operator", "or", "or_eq", "private", "protected", "public", "reflexpr",
            "register", "reinterpret_cast", "requires", "return", "sizeof", "static",
            "static_assert", "static_cast", "struct", "switch", "template", "this",
            "thread_local", "throw", "true", "try", "typedef", "typeid", "typename",
            "union", "unsigned", "using", "virtual", "void", "volatile", "wchar_t",
            "while", "xor", "or_eq", "import", "module"
        ),
        types = setOf(
            "bool", "char", "char8_t", "char16_t", "char32_t", "double", "float",
            "int", "long", "short", "signed", "unsigned", "size_t", "ssize_t",
            "int8_t", "int16_t", "int32_t", "int64_t", "uint8_t", "uint16_t",
            "uint32_t", "uint64_t", "string", "vector", "map", "set", "unique_ptr",
            "shared_ptr", "ostream", "istream", "iostream"
        ),
        singleLineComment = "//",
        multiLineCommentStart = "/*",
        multiLineCommentEnd = "*/",
    ),

    RUST(
        displayName = "Rust",
        extension = "rs",
        keywords = setOf(
            "as", "async", "await", "break", "const", "continue", "crate", "dyn",
            "else", "enum", "extern", "false", "fn", "for", "if", "impl", "in",
            "let", "loop", "match", "mod", "move", "mut", "pub", "ref", "return",
            "self", "Self", "static", "struct", "super", "trait", "true", "type",
            "union", "unsafe", "use", "where", "while", "macro_rules", "macro"
        ),
        types = setOf(
            "i8", "i16", "i32", "i64", "i128", "isize", "u8", "u16", "u32", "u64",
            "u128", "usize", "f32", "f64", "bool", "char", "str", "String",
            "Option", "Result", "Vec", "Box", "Rc", "Arc", "Cell", "RefCell"
        ),
        singleLineComment = "//",
        multiLineCommentStart = "/*",
        multiLineCommentEnd = "*/",
    ),

    GO(
        displayName = "Go",
        extension = "go",
        keywords = setOf(
            "break", "default", "func", "interface", "select", "case", "defer", "go",
            "map", "struct", "chan", "else", "goto", "package", "switch", "const",
            "fallthrough", "if", "range", "type", "continue", "for", "import", "return",
            "var"
        ),
        types = setOf(
            "bool", "string", "int", "int8", "int16", "int32", "int64",
            "uint", "uint8", "uint16", "uint32", "uint64", "uintptr",
            "byte", "rune", "float32", "float64", "complex64", "complex128",
            "error", "nil", "any"
        ),
        singleLineComment = "//",
        multiLineCommentStart = "/*",
        multiLineCommentEnd = "*/",
    ),

    JAVASCRIPT(
        displayName = "JavaScript",
        extension = "js",
        keywords = setOf(
            "async", "await", "break", "case", "catch", "class", "const", "continue",
            "debugger", "default", "delete", "do", "else", "export", "extends",
            "finally", "for", "from", "function", "if", "import", "in", "instanceof",
            "let", "new", "of", "return", "static", "super", "switch", "this",
            "throw", "try", "typeof", "var", "void", "while", "with", "yield",
            "true", "false", "null", "undefined", "NaN", "Infinity",
        ),
        types = setOf(
            "Array", "Boolean", "Date", "Error", "Function", "JSON", "Map", "Math",
            "Number", "Object", "Promise", "Proxy", "RegExp", "Set", "String",
            "Symbol", "WeakMap", "WeakSet", "BigInt", "console",
        ),
        singleLineComment = "//",
        multiLineCommentStart = "/*",
        multiLineCommentEnd = "*/",
    ),

    PYTHON(
        displayName = "Python",
        extension = "py",
        keywords = setOf(
            "and", "as", "assert", "async", "await", "break", "class", "continue",
            "def", "del", "elif", "else", "except", "finally", "for", "from",
            "global", "if", "import", "in", "is", "lambda", "nonlocal", "not",
            "or", "pass", "raise", "return", "try", "while", "with", "yield",
            "True", "False", "None",
        ),
        types = setOf(
            "int", "float", "str", "bool", "list", "dict", "tuple", "set",
            "frozenset", "bytes", "bytearray", "memoryview", "complex", "range",
            "type", "object", "Exception", "print", "len", "input", "open",
        ),
        singleLineComment = "#",
        multiLineCommentStart = "\"\"\"",
        multiLineCommentEnd = "\"\"\"",
    ),

    // Any other file (.txt, .md, .json, .sh, Makefile, ...): no highlighting, no
    // compiler, no language server. It used to fall back to C, so Run called gcc on a
    // README and clangd was handed Markdown.
    TEXT(
        displayName = "Text",
        extension = "txt",
        keywords = emptySet(),
        types = emptySet(),
        singleLineComment = "",
        multiLineCommentStart = "",
        multiLineCommentEnd = "",
    ),

    ;

    companion object {
        /**
         * Languages the app sets up (their compilers are installed on first start) and
         * lists in Settings. Go and Rust only keep syntax highlighting for opened files.
         */
        val BUILT_IN = listOf(C, CPP, JAVASCRIPT, PYTHON)

        private val extensionMap: Map<String, Language> = buildMap {
            Language.entries.forEach { put(it.extension, it) }
            put("h", C)
            put("hpp", CPP); put("cc", CPP); put("cxx", CPP); put("hxx", CPP); put("h++", CPP)
            put("mjs", JAVASCRIPT); put("cjs", JAVASCRIPT)
            put("jsx", JAVASCRIPT); put("ts", JAVASCRIPT); put("tsx", JAVASCRIPT)
            put("pyw", PYTHON); put("pyi", PYTHON)
        }

        fun fromExtension(ext: String): Language? =
            extensionMap[ext.lowercase()]
    }
}
