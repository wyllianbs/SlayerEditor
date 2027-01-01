package com.slayereditor.app.data

/**
 * Reorderable actions on the terminal (console) toolbar. The tab menu (☰) on the
 * left and the D-pad are fixed and not listed here. STOP is shown only while a
 * program runs, but keeps its configured position.
 */
enum class ConsoleItem {
    ESC,
    TAB,
    STOP,
    CLEAR,
    PASTE,
    COPY;

    companion object {
        val DEFAULT: List<ConsoleItem> = listOf(ESC, TAB, STOP, CLEAR, PASTE, COPY)

        /** Items collapsed into the overflow (⋮) menu first when space runs out. */
        val DEFAULT_OVERFLOW: Set<ConsoleItem> = setOf(PASTE, COPY)

        fun fromNames(names: List<String>): List<ConsoleItem> =
            mergeWithDefault(names.mapNotNull { n -> entries.firstOrNull { it.name == n } }.distinct(), DEFAULT)

        fun overflowFromNames(names: List<String>?): Set<ConsoleItem>? =
            names?.mapNotNull { n -> entries.firstOrNull { it.name == n } }?.toSet()
    }
}

/**
 * Keeps a persisted order and inserts any items missing from it (added in an
 * upgrade) near their default position, so upgrades never drop actions.
 */
internal fun <T> mergeWithDefault(parsed: List<T>, default: List<T>): List<T> {
    if (parsed.isEmpty()) return default
    val seen = parsed.toSet()
    val result = parsed.toMutableList()
    for (item in default.filter { it !in seen }) {
        val defaultIdx = default.indexOf(item)
        val insertAt = result.indices.firstOrNull { default.indexOf(result[it]) > defaultIdx } ?: result.size
        result.add(insertAt, item)
    }
    return result
}
